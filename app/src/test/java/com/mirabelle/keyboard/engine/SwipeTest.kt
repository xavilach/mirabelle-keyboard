package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeTest {

    private val centers = KeyGeometry.centers(KeyLayouts.QWERTY)

    private val words = listOf("help" to 5000, "heap" to 5000, "hoop" to 5000, "hip" to 5000, "hump" to 5000, "hello" to 5000)
    private val p = DeterministicPredictor().apply { loadDictionary(words.map { WordEntry(it.first, it.second) }) }

    /** The finger's path along [word]'s keys, [steps] points per key-to-key stroke. */
    private fun path(word: String, steps: Int = 7, dx: Float = 0f, dy: Float = 0f): List<Pair<Float, Float>> {
        val keys = word.map { centers.getValue(it) }
        val out = ArrayList<Pair<Float, Float>>()
        for (k in 1 until keys.size) {
            for (s in 0 until steps) {
                val f = s.toFloat() / steps
                out += (keys[k - 1].first + f * (keys[k].first - keys[k - 1].first) + dx) to
                    (keys[k - 1].second + f * (keys[k].second - keys[k - 1].second) + dy)
            }
        }
        out += keys.last().let { (it.first + dx) to (it.second + dy) }
        return out
    }

    @Test
    fun eachWordsOwnPathFindsIt() {
        // Spec: K-2
        for ((w, _) in words.filter { it.first.endsWith("p") }) {
            assertEquals(w, p.predictSwipe(path(w), centers, 1f).first())
            assertEquals(w, p.predictSwipe(path(w, dx = 0.2f, dy = -0.15f), centers, 1f).first())
        }
        assertEquals("hello", p.predictSwipe(path("helo"), centers, 1f).first())
    }

    @Test
    fun theMoreCommonWordWinsTheSamePath() {
        // Spec: K-2
        val q = DeterministicPredictor().apply { loadDictionary(listOf(WordEntry("helo", 3000), WordEntry("hello", 6000))) }
        assertEquals(listOf("hello", "helo"), q.predictSwipe(path("helo"), centers, 1f))
        val r = DeterministicPredictor().apply { loadDictionary(listOf(WordEntry("helo", 6000), WordEntry("hello", 3000))) }
        assertEquals(listOf("helo", "hello"), r.predictSwipe(path("helo"), centers, 1f))
    }

    @Test
    fun aSlowFingerWithRepeatedPointsStillMatches() {
        // Spec: K-2
        val slow = path("hump").flatMap { listOf(it, it) }
        assertEquals("hump", p.predictSwipe(slow, centers, 1f).first())
        assertEquals("hump", p.predictSwipe(path("hump", steps = 1), centers, 1f).first())
        assertEquals("hump", p.predictSwipe(path("hump", steps = 40), centers, 1f).first())
    }

    @Test
    fun startingOffTheKeysUsesTheNearestKey() {
        // Spec: K-2
        // Far left of the keyboard, on the row of "a": no key within reach, "a" is the nearest.
        val q = DeterministicPredictor().apply { loadDictionary(listOf(WordEntry("ash", 5000))) }
        val off = listOf(-5f to 1.5f) + path("ash")
        assertEquals(listOf("ash"), q.predictSwipe(off, centers, 1f))
    }

    @Test
    fun theStartAndEndKeysMustMatch() {
        // Spec: K-2
        // From h to o: none of the words ends there.
        assertFalse(p.predictSwipe(path("ho"), centers, 1f).any { it.endsWith("p") })
        // A finger that does not move is no word.
        val h = centers.getValue('h')
        assertTrue(p.predictSwipe(listOf(h, h), centers, 1f).isEmpty())
        // Keys in other units: scaled with the key width.
        val big = centers.mapValues { (it.value.first * 100f) to (it.value.second * 100f) }
        val bigPath = path("heap").map { (it.first * 100f) to (it.second * 100f) }
        assertEquals("heap", p.predictSwipe(bigPath, big, 100f).first())
    }

    @Test
    fun onlyWordsStartingAndEndingNearTheFingerAreTried() {
        // Spec: K-2
        // Same last letter, other first letters: never offered for a swipe from h.
        val q = DeterministicPredictor().apply {
            loadDictionary(listOf("help", "map", "zap", "lap", "pop", "atop").map { WordEntry(it, 9000) } + WordEntry("hip", 1000))
        }
        val found = q.predictSwipe(path("hip"), centers, 1f)
        assertEquals(listOf("hip"), found.filter { it != "help" })
        // Same first letter, other last letters: not tried either.
        val r = DeterministicPredictor().apply {
            loadDictionary(listOf("hiz", "hiq", "hia").map { WordEntry(it, 9000) } + WordEntry("hip", 1000))
        }
        assertEquals(listOf("hip"), r.predictSwipe(path("hip"), centers, 1f))
    }
}
