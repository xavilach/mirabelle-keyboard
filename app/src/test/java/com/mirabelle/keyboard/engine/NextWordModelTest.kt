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
        assertEquals(listOf(s), NextWordModel.contextOf("first line\n", complete = true))
        assertEquals(listOf(s, "Je"), NextWordModel.contextOf("Bonjour. Je ", complete = true))
        assertEquals(listOf(s, "Salut"), NextWordModel.contextOf("Salut, ", complete = true))
        assertEquals(listOf("Hier", "j'ai"), NextWordModel.contextOf("Hier j'ai ", complete = true))
        assertEquals(listOf("seven", "eight"), NextWordModel.contextOf("six seven  eight ", complete = true))
        assertEquals(listOf("deux"), NextWordModel.contextOf("un (deux ", complete = false))
        assertNull(NextWordModel.contextOf("à 12 ", complete = true))
        assertNull(NextWordModel.contextOf("   ", complete = false)) // cut text: unknown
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

    @Test
    fun chainPredictsAndBreaksTies() {
        // Spec: N-3
        val model = NextWordModel().apply {
            load(
                sequenceOf(
                    "<s>\t10\tje 6 il 3",
                    "je\t10\tsuis 5 vais 3",
                    "ne\t10\tpas 8",
                    "eight\t20\to'clock 10 years 5",
                    "seven eight\t10\tnine 9"
                )
            )
        }
        val p = DeterministicPredictor().apply {
            loadDictionary(
                listOf(
                    WordEntry("je", 7000), WordEntry("il", 6900), WordEntry("suis", 6000),
                    WordEntry("vais", 5500), WordEntry("sous", 6100), WordEntry("pas", 6800),
                    WordEntry("no", 6500), WordEntry("not", 6600), WordEntry("new", 6100), WordEntry("now", 6200),
                    WordEntry("need", 5900), WordEntry("never", 5700), WordEntry("nine", 5000),
                    WordEntry("o'clock", 4500), WordEntry("years", 5800)
                )
            )
            nextWords = model
        }
        assertEquals(listOf("je", "il"), p.predictNext(listOf(NextWordModel.START), 3))
        assertEquals(listOf("suis", "vais"), p.predictNext(listOf("Je"), 3))
        assertEquals(emptyList<String>(), p.predictNext(listOf("inconnu"), 3))
        // Two words of context first, then one.
        assertEquals(listOf("nine", "o'clock", "years"), p.predictNext(listOf("seven", "eight"), 3))
        // A follower that starts with the typed letters is offered even where the trie keeps
        // only more frequent words: "seven eight n" -> nine first.
        val qwerty = KeyGeometry.centers(KeyLayouts.QWERTY)
        val n = p.suggest("n", touches("n", qwerty), qwerty, elision = false, previous = listOf("seven", "eight"))
        assertEquals("nine", n.words.first())
        // "sius" is one swap from "suis" and one slip from "sous" (more frequent): the word before decides.
        val centers = KeyGeometry.centers(KeyLayouts.AZERTY)
        val plain = p.suggest("sius", touches("sius", centers), centers, elision = true)
        val after = p.suggest("sius", touches("sius", centers), centers, elision = true, previous = listOf("je"))
        assertEquals("sous", plain.words.first())
        assertEquals("suis", after.words.first())
    }

    @Test
    fun seriesContinue() {
        // Spec: N-4
        val en = NextWordModel(Sequences.EN)
        assertEquals("seven", en.next(listOf("five", "six"), 3).first())
        assertEquals("seven", en.next(listOf("Five", "six"), 3).first())
        assertEquals("monday", en.next(listOf("saturday", "sunday"), 3).firstOrNull())
        assertEquals(emptyList<String>(), en.next(listOf("six"), 3)) // one word is not a series
        val fr = NextWordModel(Sequences.FR)
        assertEquals("mercredi", fr.next(listOf("lundi", "mardi"), 3).first())
        assertEquals("dix-sept", fr.next(listOf("quinze", "seize"), 3).first())
        assertEquals(listOf("seize", "dix-sept"), NextWordModel.contextOf("seize dix-sept ", complete = true))
        assertEquals("dix-huit", fr.next(NextWordModel.contextOf("seize dix-sept ", complete = true), 3).first())
        val hyp = NextWordModel().apply { load(sequenceOf("sept\t4\tjours 4")) }
        assertEquals(1.0, hyp.probability(listOf("dix-sept"), "jours"), 1e-3)
        // While typing: "five six s" -> seven first.
        val p = DeterministicPredictor().apply {
            loadDictionary(
                listOf(
                    WordEntry("seven", 4800),
                    WordEntry("so", 6700),
                    WordEntry("see", 6300),
                    WordEntry("she", 6500),
                    WordEntry("some", 6400),
                    WordEntry("say", 6200)
                )
            )
            nextWords = en
        }
        val qwerty = KeyGeometry.centers(KeyLayouts.QWERTY)
        assertEquals("seven", p.suggest("s", touches("s", qwerty), qwerty, elision = false, previous = listOf("five", "six")).words.first())
        assertEquals(listOf("seven"), p.predictNext(listOf("five", "six"), 3))
    }

    /** Typing with the word before stays under the latency budget. */

    private fun touches(typed: String, centers: KeyCenters) =
        typed.map { c -> val p = centers[c.lowercaseChar()]; KeyTouch(p?.first ?: Float.NaN, p?.second ?: Float.NaN, c) }
}
