package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoLanguageTest {

    private val en = DeterministicPredictor().apply {
        loadDictionary(
            listOf(
                WordEntry("the", 9800),
                WordEntry("is", 9600),
                WordEntry("weather", 6500),
                WordEntry("tomorrow", 6000),
                WordEntry("nice", 6200),
                WordEntry("message", 6000),
                WordEntry("on", 9300),
                WordEntry("pour", 5000),
                WordEntry("auto", 5000),
                WordEntry("automatic", 5200),
                WordEntry("tres", 3000),
                WordEntry("don't", 6200),
                WordEntry("ten", 5000),
                WordEntry("men", 5500),
                WordEntry("grace", 4600),
                WordEntry("creation", 4000),
                WordEntry("depot", 3999),
                WordEntry("ca", 4700)
            )
        )
    }
    private val fr = DeterministicPredictor().apply {
        loadDictionary(
            listOf(
                WordEntry("le", 9800),
                WordEntry("est", 9600),
                WordEntry("temps", 6600),
                WordEntry("demain", 6300),
                WordEntry("beau", 6000),
                WordEntry("message", 6000),
                WordEntry("on", 9300),
                WordEntry("pour", 9000),
                WordEntry("aujourd'hui", 6500),
                WordEntry("école", 6000),
                WordEntry("the", 5000),
                WordEntry("au", 9000),
                WordEntry("aux", 8000),
                WordEntry("hel", 2500),
                WordEntry("très", 7000),
                WordEntry("dont", 5900),
                WordEntry("t'en", 6200),
                WordEntry("m'en", 6200),
                WordEntry("grâce", 5300),
                WordEntry("création", 5100),
                WordEntry("dépôt", 4600),
                WordEntry("ça", 6500)
            )
        )
    }
    private val auto = AutoLanguage(en, fr)
    private val centers = KeyGeometry.centers(KeyLayouts.QWERTY)

    private fun pick(typed: String, before: String, base: Boolean = false) = auto.suggest(
        typed,
        emptyList(),
        centers,
        AutoLanguage.recentWords(before),
        previous = null,
        baseFrench = base,
        earlier = AutoLanguage.earlierWords(before)
    )

    @Test
    fun aWordOfOneLanguageGoesToThatLanguage() {
        // Spec: L-1, L-3
        assertTrue(pick("demain", "").french)
        assertFalse(pick("tomorrow", "").french)
        assertEquals(-1, pick("demain", "the weather is ").suggestions.spaceIndex)
    }

    @Test
    fun aTypoGoesToTheLanguageWithTheBetterMatch() {
        // Spec: L-6
        val p = pick("demaim", "")
        assertTrue(p.french)
        assertEquals("demain", p.suggestions.spaceWord)
        val q = pick("tomorrpw", "")
        assertFalse(q.french)
        assertEquals("tomorrow", q.suggestions.spaceWord)
    }

    @Test
    fun aWordOfBothLanguagesFollowsTheSentence() {
        // Spec: L-4, L-5
        assertTrue(pick("message", "le temps est ").french)
        assertFalse(pick("message", "the weather is ").french)
        // No lean: the picked language.
        assertTrue(pick("message", "", base = true).french)
        assertFalse(pick("message", "", base = false).french)
    }

    @Test
    fun theLeanOnlyCountsTheCurrentSentence() {
        // Spec: L-2
        assertEquals(listOf("the", "weather"), AutoLanguage.recentWords("le temps. the weather "))
        assertEquals(emptyList<String>(), AutoLanguage.recentWords("le temps est beau.\n"))
        assertEquals(1, auto.lean(listOf("le", "temps", "the")).compareTo(0))
    }

    @Test
    fun frenchElisionIsKept() {
        // Spec: L-1
        val p = pick("l'ecole", "the ")
        assertTrue(p.french)
        assertEquals("l'école", p.suggestions.spaceWord)
    }

    @Test
    fun theLeanCountsWordsOfOneLanguageOnly() {
        // Spec: L-2
        assertEquals(2, auto.lean(listOf("le", "temps")))
        assertEquals(-2, auto.lean(listOf("the", "weather")))
        assertEquals(0, auto.lean(listOf("message", "on", "xyz")))
        assertEquals(1, auto.lean(listOf("l'école")))
        assertEquals(listOf("b", "c", "d", "e", "f", "g"), AutoLanguage.recentWords("a b c d e f g"))
        assertEquals(listOf("aujourd'hui"), AutoLanguage.recentWords("Bon! aujourd'hui"))
    }

    @Test
    fun aTypoOfBothLanguagesFollowsTheLean() {
        // Spec: L-6
        // "messagr" is one slip from "message", which both have equally.
        assertTrue(pick("messagr", "le temps est ").french)
        assertFalse(pick("messagr", "the weather is ").french)
        assertTrue(pick("messagr", "", base = true).french)
        assertFalse(pick("messagr", "", base = false).french)
        assertEquals("message", pick("messagr", "", base = true).suggestions.spaceWord)
    }

    @Test
    fun aMuchBetterMatchBeatsTheLean() {
        // Spec: L-6
        // "pout": English has "pour" at 5000, French at 9000: French wins after one English word.
        val p = pick("pout", "the ")
        assertTrue(p.french)
        assertEquals("pour", p.suggestions.words.first())
    }

    @Test
    fun aWordCountsForTheLanguageWhereItIsClearlyMoreFrequent() {
        // Spec: L-2
        // "the" is in both dictionaries, far more English: it leans English.
        assertEquals(-1, auto.lean(listOf("the")))
        assertEquals(-3, auto.lean(listOf("the", "weather", "is")))
        // Equally frequent in both: no lean.
        assertEquals(0, auto.lean(listOf("message")))
    }

    @Test
    fun aShortWordOfTheOtherLanguageIsTheStartOfAWordOfTheSentence() {
        // Spec: L-3
        // "au" is only French, but in an English sentence it starts "auto".
        val p = pick("au", "the weather is ")
        assertFalse(p.french)
        assertTrue("auto" in p.suggestions.words)
        // With no lean, a common French word goes to French.
        assertTrue(pick("au", "", base = false).french)
        // A rare French word of three letters does not switch: "hel" starts "hello".
        assertFalse(pick("hel", "", base = false).french)
        // Four letters and more is a word, not a start.
        assertTrue(pick("demain", "the weather is ").french)
    }

    @Test
    fun aLongerLeanWinsWiderGaps() {
        // Spec: L-6
        // "pout": French "pour" is far more frequent than English "pour". After one English word
        // French still wins (aMuchBetterMatchBeatsTheLean); after three, the sentence wins.
        assertFalse(pick("pout", "the weather is ").french)
        assertTrue(pick("pout", "le temps est ").french)
    }

    @Test
    fun atTheStartOfASentenceTheWordDecidesNotTheLanguagePickedBefore() {
        // Spec: L-5
        // "the" is in both, far more English: English even after French was picked.
        assertFalse(pick("the", "", base = true).french)
        assertTrue(pick("pour", "", base = false).french)
        // A slip from it too, with no lean bonus for the language picked before.
        assertFalse(pick("tje", "", base = true).french)
        assertFalse(pick("tomorrpw", "", base = true).french)
        // Equally frequent: the language picked before.
        assertTrue(pick("on", "", base = true).french)
        assertFalse(pick("on", "", base = false).french)
    }

    @Test
    fun aWordWithoutItsAccentsIsAWordOfThatLanguage() {
        // Spec: L-2, L-3, L-7
        // "tres" is a rare English word and French "très" without its accent: in a French
        // sentence it is French, and Space offers the accent.
        val p = pick("tres", "le temps est ")
        assertTrue(p.french)
        assertEquals("très", p.suggestions.spaceWord)
        assertFalse(pick("tres", "the weather is ").french)
        // "ecole" spells "école".
        assertTrue(pick("ecole", "", base = false).french)
        assertEquals(7000, fr.bareFrequency("tres"))
        assertEquals(6500, fr.bareFrequency("aujourdhui"))
        assertEquals(0, fr.bareFrequency("xyz"))
    }

    @Test
    fun atTheStartOfASentenceTheSentencesBeforeDecide() {
        // Spec: L-5
        // "on" is as frequent in both: after French sentences it is French, after English ones
        // English, whatever language was picked before.
        assertTrue(pick("on", "le temps est beau. ", base = false).french)
        assertFalse(pick("on", "the weather is nice. ", base = true).french)
        // Nothing before: the language picked before.
        assertTrue(pick("on", "", base = true).french)
        assertEquals(listOf("le", "temps"), AutoLanguage.earlierWords("le temps. the weather "))
        assertEquals(emptyList<String>(), AutoLanguage.earlierWords("the weather "))
    }

    @Test
    fun theLeanCountsWordsTypedWithoutAccentsOrApostrophes() {
        // Spec: L-2
        // "tres" is French "très"; "dont" is English "don't" as much as French "dont".
        assertEquals(1, auto.lean(listOf("tres")))
        assertEquals(0, auto.lean(listOf("dont")))
        assertFalse(pick("weathet", "dont ", base = false).french)
        // Unaccented French elision ("l'ecole") counts for French.
        assertEquals(1, auto.lean(listOf("l'ecole")))
    }

    @Test
    fun emptyCandidatesKeepLeanAndTieAtSentenceStartKeepsBase() {
        // Spec: L-6, W-20
        assertTrue(pick("zzzzz", "le temps est ").french)
        assertFalse(pick("zzzzz", "the weather is ").french)
        // At sentence start (no current-sentence lean), a tie keeps baseFrench, not earlier sentences.
        assertFalse(pick("messagr", "le temps est beau. ", base = false).french)
        assertTrue(pick("messagr", "the weather is nice. ", base = true).french)
    }

    /** The finger's path along [word]'s keys, straight from key to key. */
    private fun path(word: String): List<Pair<Float, Float>> = word.map { centers.getValue(it) }

    private fun swiped(auto: AutoLanguage, word: String, before: String, base: Boolean) =
        auto.swipe(path(word), centers, 1f, AutoLanguage.recentWords(before), base, AutoLanguage.earlierWords(before))

    @Test
    fun aSwipedWordOfOneLanguageGoesThere() {
        // Spec: L-9
        val french = swiped(auto, "demain", "", base = false)
        assertTrue(french.french)
        assertEquals("demain", french.words.first())
        val english = swiped(auto, "weather", "", base = true)
        assertFalse(english.french)
        assertEquals("weather", english.words.first())
        // No word in either: nothing, in the language picked before.
        assertEquals(emptyList<String>(), swiped(auto, "zx", "", base = true).words)
        assertTrue(swiped(auto, "zx", "", base = true).french)
        assertFalse(swiped(auto, "zx", "", base = false).french)
    }

    @Test
    fun aSwipedWordOfBothLanguagesFollowsTheSentence() {
        // Spec: L-9, L-4, L-5
        assertTrue(swiped(auto, "message", "le temps est ", base = false).french)
        assertFalse(swiped(auto, "message", "the weather is ", base = true).french)
        // At the start of a sentence: where it is clearly more frequent, else the sentences
        // before, else the language picked before.
        assertTrue(swiped(auto, "pour", "", base = false).french)
        assertFalse(swiped(auto, "pour", "the weather is ", base = true).french)
        assertTrue(swiped(auto, "message", "le temps est beau. ", base = false).french)
        assertFalse(swiped(auto, "message", "the weather is nice. ", base = true).french)
        assertTrue(swiped(auto, "message", "", base = true).french)
        assertFalse(swiped(auto, "message", "", base = false).french)
    }

    @Test
    fun theLeanTipsACloseSwipeButNotAClearOne() {
        // Spec: L-9
        val en = DeterministicPredictor().apply {
            loadDictionary(listOf(WordEntry("tone", 5000), WordEntry("the", 7000), WordEntry("weather", 6000), WordEntry("is", 7000)))
        }
        val fr = DeterministicPredictor().apply {
            loadDictionary(listOf(WordEntry("tome", 5000), WordEntry("le", 7000), WordEntry("temps", 6000), WordEntry("est", 7000)))
        }
        val pair = AutoLanguage(en, fr)
        val exact = swiped(pair, "tone", "", base = true)
        assertFalse(exact.french)
        assertEquals("tone", exact.words.first())
        assertEquals("tome", swiped(pair, "tome", "", base = false).words.first())
        // One key off in the middle: the French sentence takes it, and the English one its own.
        assertEquals("tome", swiped(pair, "tone", "le temps est ", base = false).words.first())
        assertEquals("tone", swiped(pair, "tome", "the weather is ", base = true).words.first())
        // A path that fits only one language's word stays there whatever the sentence.
        assertEquals("weather", swiped(pair, "weather", "le temps est ", base = true).words.first())
    }

    @Test
    fun aCommonEnglishWordIsNotAFrenchOneWithoutItsAccents() {
        // Spec: L-2, L-3, L-7
        for (word in listOf("Ten", "Men", "Grace", "creation")) {
            for (base in listOf(false, true)) {
                val p = pick(word, "", base = base)
                assertFalse(word, p.french)
                assertNull(word, p.suggestions.spaceWord)
            }
            assertEquals(word, -1, auto.lean(listOf(word)))
        }
        // In a French sentence it is the French word without its accents.
        assertEquals("création", pick("creation", "le temps est ").suggestions.spaceWord)
        // Typed with them, it is French.
        assertEquals(1, auto.lean(listOf("création")))
        // A rarer English word, or one of two letters, is outranked.
        assertEquals("très", pick("tres", "").suggestions.spaceWord)
        assertEquals("dépôt", pick("depot", "").suggestions.spaceWord)
        assertEquals("ça", pick("ca", "").suggestions.spaceWord)
    }
}
