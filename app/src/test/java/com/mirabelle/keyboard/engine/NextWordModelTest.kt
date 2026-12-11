package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextWordModelTest {

    private fun model(vararg lines: String) = NextWordModel(Sequences.EN).apply { load(lines.asSequence()) }

    @Test
    fun probabilitiesComeFromTheCounts() {
        // Spec: N-3
        val m = model("the\t10\tcat 5 dog 3")
        assertFalse(m.isEmpty)
        assertEquals(0.5, m.probability(listOf("the"), "cat"), 1e-3)
        assertEquals(0.3, m.probability(listOf("The"), "dog"), 1e-3)
        assertEquals(0.0, m.probability(listOf("the"), "cow"), 0.0)
        assertEquals(listOf("cat", "dog"), m.next(listOf("the"), 5))
        assertEquals(listOf("cat"), m.next(listOf("the"), 1))
        // A follower counted at all keeps a little probability.
        assertTrue(model("the\t100000\tcat 1").probability(listOf("the"), "cat") > 0.0)
    }

    @Test
    fun malformedLinesAreSkipped() {
        // Spec: N-3
        val m = model(
            "\t10\tcat 5", // no word
            "the 10 cat 5", // no tabs
            "the\t10", // one tab
            "a\t0\tcat 5", // no total
            "an\tx\tcat 5",
            "my\t10\tcat", // no pair
            "the\t10\tdog 5"
        )
        assertEquals(listOf("dog"), m.next(listOf("the"), 5))
        assertTrue(m.next(listOf("a"), 5).isEmpty())
        assertTrue(m.next(listOf("my"), 5).isEmpty())
        assertTrue(model().isEmpty)
        assertTrue(model().followers(listOf("the")).isEmpty())
    }

    @Test
    fun thePairIsMixedWithTheLastWord() {
        // Spec: N-1, N-3
        val m = model("the\t10\tcat 10", "see the\t10\tdog 10")
        val f = m.followers(listOf("see", "the"))
        assertEquals(NextWordModel.PAIR_WEIGHT, f.getValue("dog"), 1e-3)
        assertEquals(1 - NextWordModel.PAIR_WEIGHT, f.getValue("cat"), 1e-3)
        assertEquals(listOf("dog", "cat"), m.next(listOf("see", "the"), 5))
        // An unseen pair: the last word alone, at full weight.
        assertEquals(1.0, m.followers(listOf("eat", "the")).getValue("cat"), 1e-3)
        assertTrue(m.followers(null).isEmpty())
        assertTrue(m.followers(listOf("unknown")).isEmpty())
        assertTrue(m.next(emptyList(), 3).isEmpty())
    }

    @Test
    fun aSeriesInProgressIsNearlyCertain() {
        // Spec: N-4
        val m = model("two\t10\tof 10")
        assertEquals("three", m.sequel(listOf("one", "two")))
        assertEquals(0.9, m.followers(listOf("one", "two")).getValue("three"), 1e-9)
        assertEquals("three", m.next(listOf("one", "two"), 2).first())
        assertNull(m.sequel(listOf("two")))
    }

    @Test
    fun seriesCanBeTurnedOff() {
        // Spec: N-4
        val m = model("two\t10\tof 10")
        m.series = emptyList()
        assertNull(m.sequel(listOf("one", "two")))
        assertEquals(listOf("of"), m.next(listOf("one", "two"), 2))
        m.series = Sequences.EN
        assertEquals("three", m.sequel(listOf("one", "two")))
    }

    @Test
    fun contextKeysAreLowerCaseWithPlainApostrophes() {
        // Spec: N-1
        val m = model("école\t10\test 10", "l'homme\t10\test 10")
        assertNull(m.contextKey(null))
        assertEquals(NextWordModel.START, m.contextKey(NextWordModel.START))
        assertEquals("école", m.contextKey("l'École"))
        assertEquals("école", m.contextKey("l’école"))
        assertEquals("l'homme", m.contextKey("L’homme"))
        assertEquals("l'inconnu", m.contextKey("l'inconnu"))
        assertEquals("'école", m.contextKey("'école"))
        assertEquals("école'", m.contextKey("école'"))
        assertEquals(1.0, m.followers(listOf("d'école")).getValue("est"), 1e-3)
    }

    @Test
    fun manyContextsAndFollowersLoad() {
        // Spec: N-3
        val lines = (0 until 20_000).map { i -> "w$i\t8\ta$i 4 b$i 2 c$i 1 d$i 1" }
        val m = NextWordModel().apply { load(lines.asSequence()) }
        assertEquals(listOf("a0", "b0", "c0", "d0"), m.next(listOf("w0"), 5))
        assertEquals(listOf("a19999", "b19999", "c19999", "d19999"), m.next(listOf("w19999"), 5))
        assertEquals(0.25, m.probability(listOf("w12345"), "b12345"), 1e-3)
    }

    @Test
    fun contextOfTakesTheLastTwoWordsOfTheSentence() {
        // Spec: N-1
        val s = NextWordModel.START
        assertEquals(listOf(s), NextWordModel.contextOf("", complete = true))
        assertNull(NextWordModel.contextOf("", complete = false))
        assertEquals(listOf(s), NextWordModel.contextOf("Done. ", complete = false))
        assertEquals(listOf(s), NextWordModel.contextOf("Done. \"", complete = false))
        assertNull(NextWordModel.contextOf("Done. 42 ", complete = false))
        assertEquals(listOf(s, "hello"), NextWordModel.contextOf("hello ", complete = true))
        assertEquals(listOf("hello"), NextWordModel.contextOf("hello ", complete = false))
        assertEquals(listOf(s, "hello"), NextWordModel.contextOf("Ok! (hello ", complete = false))
        assertEquals(listOf("big", "cat"), NextWordModel.contextOf("the big cat ", complete = true))
        assertEquals(listOf("big", "cat"), NextWordModel.contextOf("the big, cat, ", complete = true))
        assertEquals(listOf("cat"), NextWordModel.contextOf("the big: cat ", complete = true))
        assertNull(NextWordModel.contextOf("the cat 42 ", complete = true))
        assertEquals(listOf("x", "hello"), NextWordModel.contextOf("x hello ", complete = false))
    }

    @Test
    fun thePairWeightScalesEachEstimate() {
        // Spec: N-3
        val m = model("the\t10\tcat 5 dog 5", "see the\t10\tdog 5 cow 5")
        val f = m.followers(listOf("see", "the"))
        assertEquals(NextWordModel.PAIR_WEIGHT * 0.5, f.getValue("cow"), 1e-3)
        assertEquals((1 - NextWordModel.PAIR_WEIGHT) * 0.5, f.getValue("cat"), 1e-3)
        assertEquals(0.5, f.getValue("dog"), 1e-3)
    }

    @Test
    fun aMarkAtTheVeryStartEndsASentence() {
        // Spec: N-1
        val s = NextWordModel.START
        assertEquals(listOf(s, "hello"), NextWordModel.contextOf(".hello ", complete = false))
        assertEquals(listOf(s), NextWordModel.contextOf(".", complete = false))
    }
}
