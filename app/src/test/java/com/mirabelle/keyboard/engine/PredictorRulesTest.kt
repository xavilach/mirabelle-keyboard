package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The word engine's rules one at a time, each on a dictionary made for it. */
class PredictorRulesTest {

    private val qwerty = KeyGeometry.centers(KeyLayouts.QWERTY)
    private val azerty = KeyGeometry.centers(KeyLayouts.AZERTY)

    private fun dict(vararg words: Pair<String, Int>) =
        DeterministicPredictor().apply { loadDictionary(words.map { WordEntry(it.first, it.second) }) }

    private fun taps(typed: String, centers: KeyCenters = qwerty) =
        typed.map { c -> centers[c.lowercaseChar()].let { KeyTouch(it?.first ?: Float.NaN, it?.second ?: Float.NaN, c) } }

    private fun DeterministicPredictor.en(typed: String) = suggest(typed, taps(typed), qwerty, elision = false)
    private fun DeterministicPredictor.fr(typed: String) = suggest(typed, taps(typed, azerty), azerty, elision = true)

    @Test
    fun loadingADictionaryReplacesTheOldOne() {
        // Spec: W-1
        val p = dict("hello" to 5000)
        p.loadDictionary(listOf(WordEntry("world", 5000), WordEntry("'", 9000)))
        assertFalse(p.isWord("hello"))
        assertTrue(p.isWord("world"))
        assertTrue(p.en("hell").words.isEmpty())
        val centers = qwerty
        val swipe = listOf(centers.getValue('h'), centers.getValue('e'), centers.getValue('o'))
        assertFalse("hello" in p.predictSwipe(swipe, centers, 1f))
    }

    @Test
    fun theTrieKeepsTheFiveMostFrequentCompletions() {
        // Spec: W-1
        val p = dict(
            "cab" to 1000,
            "cad" to 2000,
            "caf" to 3000,
            "cag" to 4000,
            "cah" to 5000,
            "cak" to 6000,
            "cam" to 2000
        )
        val words = p.en("ca").words
        assertEquals(listOf("cak", "cah", "cag", "caf", "cad"), words)
        assertEquals(listOf('k', 'h'), p.nextLetters("ca", 2))
        assertEquals(listOf('k', 'h', 'g'), p.nextLetters("CA"))
    }

    @Test
    fun nextLetterProbabilitiesShareTheMassOfTheWordsBelow() {
        // Spec: K-7
        val p = dict("a" to 1000, "ab" to 1000, "ac" to 1000)
        val probs = p.nextLetterProbabilities("a")
        assertEquals(1.0 / 3, probs.getValue('b'), 1e-9)
        assertEquals(1.0 / 3, probs.getValue('c'), 1e-9)
        assertEquals(setOf('b', 'c'), probs.keys)
        // A letter that leads to ten times the usage gets ten times the share.
        val q = dict("ab" to 2000, "ac" to 1000).nextLetterProbabilities("a")
        assertEquals(10.0 / 11, q.getValue('b'), 1e-9)
    }

    @Test
    fun spaceNeedsAClearWinner() {
        // Spec: W-3
        // g and d are both one key from f: the same cost, so frequency decides, by SPACE_MARGIN.
        assertEquals(-1, dict("gat" to 5000, "dat" to 5000).en("fat").spaceIndex)
        assertEquals(-1, dict("gat" to 5000, "dat" to 4500).en("fat").spaceIndex)
        assertEquals("gat", dict("gat" to 5000, "dat" to 4300).en("fat").spaceWord)
        assertEquals("gat", dict("gat" to 5000).en("fat").spaceWord)
    }

    @Test
    fun theCorrectionLevelSetsTheMargin() {
        // Spec: W-13
        fun level(rule: SpaceRule, dat: Int) = dict("gat" to 5000, "dat" to dat).apply { spaceRule = rule }.en("fat")
        // Gentle: a lead of 1.0 is needed.
        assertEquals(-1, level(SpaceRule.GENTLE, 4100).spaceIndex)
        assertEquals("gat", level(SpaceRule.GENTLE, 3900).spaceWord)
        // Bold: a lead of 0.3 is enough.
        assertEquals(-1, level(SpaceRule.BOLD, 4800).spaceIndex)
        assertEquals("gat", level(SpaceRule.BOLD, 4600).spaceWord)
        // Normal sits between: 0.5 is not enough, 0.7 is.
        assertEquals(-1, level(SpaceRule.NORMAL, 4500).spaceIndex)
        assertEquals("gat", level(SpaceRule.NORMAL, 4300).spaceWord)
    }

    @Test
    fun theCorrectionLevelSetsTheTapSlack() {
        // Spec: W-13
        // "dtslll" is 0.75 key units further from the taps than "stall" but far more common.
        fun level(rule: SpaceRule) = dict("stall" to 3000, "dtslll" to 9000).apply { spaceRule = rule }.en("stalll")
        assertEquals(-1, level(SpaceRule.NORMAL).spaceIndex)
        assertEquals(-1, level(SpaceRule.GENTLE).spaceIndex)
        assertEquals("dtslll", level(SpaceRule.BOLD).spaceWord)
        assertEquals(-1, level(SpaceRule(0.6, 0.7)).spaceIndex)
    }

    @Test
    fun spaceKeepsTheWordWhenTheTapsPointElsewhere() {
        // Spec: W-9
        // "stalll": "stall" is one doubled letter away (0.45); "dtslll" two slips (1.2) but far more common.
        val both = dict("stall" to 3000, "dtslll" to 9000).en("stalll")
        assertEquals("dtslll", both.words.first())
        assertEquals(-1, both.spaceIndex)
        assertEquals("dtslll", dict("dtslll" to 9000).en("stalll").spaceWord)
    }

    @Test
    fun spaceOnlyChangesTheLengthByOneLetter() {
        // Spec: W-3
        assertEquals("tomorrow", dict("tomorrow" to 9000).en("tomorow").spaceWord)
        val far = dict("tomorrow" to 9000).en("tmorow")
        assertTrue("tomorrow" in far.words)
        assertEquals(-1, far.spaceIndex)
    }

    @Test
    fun spaceDoesNotCorrectAnUnfinishedWord() {
        // Spec: W-3
        // "beay" is likelier on its way to "beautiful" (y is next to u) than a slip for "beat".
        val s = dict("beautiful" to 9000, "beat" to 2000).en("beay")
        assertEquals("beautiful", s.words.first())
        assertEquals(Kind.COMPLETION, s.candidates.first().kind)
        assertEquals(-1, s.spaceIndex)
        assertEquals("beat", dict("beat" to 2000).en("beay").spaceWord)
    }

    @Test
    fun aForeignWordOnlyGainsAccentsOrAnApostrophe() {
        // Spec: W-9
        val p = dict("don't" to 8000, "gat" to 9000, "ge" to 9000)
        p.isForeignWord = { it in setOf("dont", "fat", "fe") }
        assertEquals("don't", p.en("dont").spaceWord)
        assertEquals(-1, p.en("fat").spaceIndex)
        // Two letters are too few to tell the languages apart.
        assertEquals("ge", p.en("fe").spaceWord)
    }

    @Test
    fun aCapitalisedOnlyWordIsRecased() {
        // Spec: W-3
        val p = dict("I" to 9900, "I'm" to 9000, "in" to 9500)
        assertEquals("I'm", p.en("i'm").spaceWord)
        assertEquals(Kind.CORRECTION, p.en("i'm").candidates.first().kind)
        assertNull(p.en("in").spaceWord)
        assertNull(p.en("I'm").spaceWord)
    }

    @Test
    fun oneCapitalIsNotAllCaps() {
        // Spec: W-11
        val p = dict("tomorrow" to 9000, "tried" to 7000)
        assertTrue("Tomorrow" in p.en("T").words)
        assertTrue("TOMORROW" in p.en("TO").words)
        assertTrue("Tomorrow" in p.en("To").words)
    }

    @Test
    fun aTypedAccentTheWordDoesNotHaveCosts() {
        // Spec: W-2
        val p = dict("cote" to 6000, "côté" to 6000)
        assertEquals("côté", p.fr("côte").words.first())
        assertEquals("cote", p.fr("cotè").words.first())
    }

    @Test
    fun frenchElisionsAreShortPrefixes() {
        // Spec: W-2
        val p = dict("école" to 8000, "est" to 9000)
        assertEquals("l'école", p.fr("l'ecole").spaceWord)
        assertEquals("qu'école", p.fr("qu'ecole").spaceWord)
        assertEquals("jusqu'école", p.fr("jusqu'ecole").spaceWord)
        assertEquals("quoiqu'école", p.fr("quoiqu'ecole").spaceWord)
        assertFalse(p.fr("ell'ecole").words.any { it.endsWith("'école") })
        assertFalse(p.isWordWithElision("you'est", elision = true))
        // The elision counts towards the length: "l'ecol" is one letter short of "l'école".
        assertEquals("l'école", p.fr("l'ecol").spaceWord)
        assertFalse(p.fr("abcd'ecole").words.any { it.endsWith("'école") })
        val bare = p.fr("l'")
        assertTrue(bare.candidates.isEmpty())
        assertEquals(-1, bare.spaceIndex)
        assertTrue(p.isWordWithElision("l'est", elision = true))
        assertFalse(p.isWordWithElision("l'est", elision = false))
        assertFalse(p.isWordWithElision("'est", elision = true))
        assertTrue(p.fr("qu'est").typedIsWord)
    }

    @Test
    fun splitsNeedTwoLettersEachSide() {
        // Spec: W-5
        val p = dict("to" to 9000, "be" to 9000, "a" to 9500, "tree" to 7000)
        assertTrue("to be" in p.en("tobe").words)
        assertFalse("a tree" in p.en("atree").words)
        assertFalse(p.en("tob").words.any { ' ' in it })
        assertTrue("TO BE" in p.en("TOBE").words)
        assertTrue("To be" in p.en("Tobe").words)
        assertEquals(Kind.SPLIT, p.en("tobe").candidates.first { it.word == "to be" }.kind)
    }

    @Test
    fun aRareWordOfTwoCommonOnesAlsoGetsTheSplit() {
        // Spec: W-5
        fun splitOf(ofthe: Int, of: Int) = "of the" in dict("of" to of, "the" to 9000, "ofthe" to ofthe).en("ofthe").words
        assertTrue(splitOf(ofthe = 3000, of = 6000))
        assertFalse(splitOf(ofthe = 3500, of = 6000))
        assertFalse(splitOf(ofthe = 3000, of = 5999))
    }

    @Test
    fun aBottomRowLetterCanStandForTheSpace() {
        // Spec: W-5
        val p = dict("I" to 9900, "tried" to 7000)
        val noKeys = p.suggest("ibtried", emptyList(), emptyMap(), elision = false)
        assertTrue("I tried" in noKeys.words)
        assertTrue("I tried" in p.en("intried").words)
        assertFalse("I tried" in p.en("iktried").words)
        // The space key letter must have a word after it.
        assertFalse(dict("in" to 9000).en("inb").words.any { ' ' in it })
    }

    @Test
    fun mergeNeedsOneHalfThatIsNotAWord() {
        // Spec: W-5
        val p = dict("good" to 8000, "goodness" to 3000, "aujourd'hui" to 9000)
        assertEquals("goodness", p.mergeWith("good", "ness"))
        assertEquals("Aujourd'hui", p.mergeWith("Aujourd", "hui"))
        assertNull(p.mergeWith("", "ness"))
        assertNull(p.mergeWith("good", ""))
        assertNull(p.mergeWith("foo", "bar"))
    }

    @Test
    fun costsFollowTheTaps() {
        // Spec: W-1
        val p = dict("hello" to 5000)
        fun cost(typed: String) = p.en(typed).candidates.first { it.word == "hello" }.cost
        assertEquals(0.45, cost("helllo"), 1e-9) // doubled
        assertEquals(0.4, cost("helo"), 1e-9) // doubled letter typed once
        assertEquals(0.7, cost("hlelo"), 1e-9) // swapped
        assertEquals(TuningConfig.SUB_NEAR, cost("hrllo"), 1e-6) // r is one key from e
        assertEquals(0.75, cost("hellko"), 1e-9) // k slipped in next to l
        assertEquals(1.0, cost("hellvo"), 1e-9) // v is far from l and o
        assertEquals(1.0, cost("ello"), 1e-9)
        // Unknown tap positions fall back to the key centres; a key without a centre is far.
        val nan = p.suggest("hrllo", "hrllo".map { KeyTouch(Float.NaN, Float.NaN, it) }, qwerty, false)
        assertEquals(TuningConfig.SUB_NEAR, nan.candidates.first().cost, 1e-6)
        val far = p.suggest("hrllo", emptyList(), qwerty - 'r', false)
        assertEquals(TuningConfig.SUB_FAR, far.candidates.first().cost, 1e-6)
    }

    @Test
    fun aTapBetweenKeysCostsLessThanAFullKey() {
        // Spec: W-1
        val p = dict("hello" to 5000)
        val touches = taps("hrllo").toMutableList()
        val e = qwerty.getValue('e')
        touches[1] = KeyTouch(e.first + 0.5f, e.second, 'r')
        assertEquals(TuningConfig.SUB_NEAR * 0.5, p.suggest("hrllo", touches, qwerty, false).candidates.first().cost, 1e-6)
        touches[1] = KeyTouch(e.first + 2f, e.second, 'r')
        assertEquals(
            TuningConfig.SUB_NEAR + TuningConfig.SUB_SLOPE,
            p.suggest("hrllo", touches, qwerty, false).candidates.first().cost,
            1e-6
        )
    }

    @Test
    fun aCorrectionReachedAsACompletionKeepsItsCorrectionCost() {
        // Spec: W-1, W-3
        val p = dict("tomorrow" to 9000)
        val s = p.en("tomorro")
        val c = s.candidates.single()
        assertEquals(Kind.CORRECTION, c.kind)
        assertEquals(1.0, c.cost, 1e-9)
        assertEquals(0, s.spaceIndex)
    }

    @Test
    fun suggestionsAreCappedAndSorted() {
        // Spec: W-1
        val p = dict("cab" to 1000, "cad" to 2000, "caf" to 3000, "cag" to 4000, "cah" to 5000)
        assertEquals(2, p.suggest("ca", taps("ca"), qwerty, false, limit = 2).candidates.size)
        val scores = p.en("ca").candidates.map { it.score }
        assertEquals(scores.sorted(), scores)
        assertEquals(Suggestions.EMPTY, p.en(""))
        assertTrue(p.en("ca").words.isNotEmpty())
        assertFalse(p.en("ca").typedIsWord)
    }

    @Test
    fun swipeNeedsAPathAndKeys() {
        // Spec: K-2
        val p = dict("hello" to 5000, "help" to 5200, "hell" to 4000)
        val path = listOf(qwerty.getValue('h'), qwerty.getValue('e'), qwerty.getValue('l'), qwerty.getValue('o'))
        assertEquals(listOf("hello"), p.predictSwipe(path, qwerty, 1f, limit = 1))
        assertTrue(p.predictSwipe(path.take(1), qwerty, 1f).isEmpty())
        assertTrue(p.predictSwipe(path, emptyMap(), 1f).isEmpty())
        assertTrue(p.predictSwipe(path, qwerty, 0f).isEmpty())
        assertTrue("hello" in p.predictSwipe(path, qwerty, 1f))
        // A swipe far longer than the word's path does not match it.
        val zigzag = path + List(10) { i -> if (i % 2 == 0) qwerty.getValue('q') else qwerty.getValue('o') }
        assertFalse("hello" in p.predictSwipe(zigzag, qwerty, 1f))
    }

    @Test
    fun predictNextUsesTheDictionarySpelling() {
        // Spec: N-3
        val p = dict("I" to 9900, "am" to 8000, "école" to 8000)
        assertTrue(p.predictNext(listOf("<s>"), 3).isEmpty())
        p.nextWords = NextWordModel().apply { load(sequenceOf("<s>\t10\ti 6 am 2 ecole 1 zzz 1")) }
        assertEquals(listOf("I", "am"), p.predictNext(listOf("<s>"), 2))
        assertEquals(listOf("I", "am"), p.predictNext(listOf("<s>"), 3)) // "ecole" is not how the dictionary spells it
    }

    @Test
    fun theSplitWithTheCommonerRarerWordWins() {
        // Spec: W-5
        // "nowhere": "no where" (rarer word 8000) or "now here" (8500).
        val s = dict("no" to 9000, "where" to 8000, "now" to 9000, "here" to 8500).en("nowhere")
        val splits = s.candidates.filter { it.kind == Kind.SPLIT }
        assertEquals(listOf("now here"), splits.map { it.word })
        assertEquals(TuningConfig.COST_WEIGHT * TuningConfig.SPLIT_COST - 8.5, splits.single().score, 1e-9)
    }

    @Test
    fun scoresAddCostAndFrequency() {
        // Spec: W-1
        val p = dict("tomorrow" to 9000)
        // A completion: its penalty plus one per letter still to type.
        val completion = p.en("tom").candidates.single()
        assertEquals(Kind.COMPLETION, completion.kind)
        val weighted = TuningConfig.COMPLETION_PENALTY + 5 * TuningConfig.COMPLETION_LETTER_PENALTY
        assertEquals(TuningConfig.COST_WEIGHT * weighted - 9.0, completion.score, 1e-9)
        // A correction: its cost alone.
        val correction = p.en("tomorroe").candidates.single()
        assertEquals(TuningConfig.COST_WEIGHT * correction.cost - 9.0, correction.score, 1e-9)
        // A typed accent the word lacks costs ACCENT_MISMATCH per letter.
        val accents = dict("cote" to 6000).fr("côtè").candidates.single()
        assertEquals(2 * TuningConfig.ACCENT_MISMATCH, accents.cost, 1e-9)
    }

    @Test
    fun spaceChoiceChecksAllCorrectionsBeforeLimit() {
        // Spec: W-3, W-9
        val p = dict("cat" to 6000, "cot" to 5900, "cataract" to 9900, "category" to 9900)
        val limited = p.suggest("cxt", emptyList(), qwerty, elision = false, limit = 1)
        assertNull(limited.spaceWord)
        val empty = dict("I" to 9900).suggest("i", emptyList(), qwerty, elision = false, limit = 0)
        assertEquals(-1, empty.spaceIndex)
    }

    @Test
    fun lettersKeyAndOverlayWorkAcrossLocales() {
        // Spec: W-1, W-17
        val prev = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale("tr", "TR"))
            assertEquals("i", "I".lettersKey())
            assertEquals("im", "I'm".lettersKey())
            val p = dict("I" to 9900)
            assertTrue(p.isWord("i"))
            p.setPersonal(listOf("Kib"))
            assertTrue(p.isPersonal("kib"))
            assertTrue(p.isWord("kib"))
        } finally {
            java.util.Locale.setDefault(prev)
        }
    }

    @Test
    fun hyphenatedWordsKeepPrefixAndNeverStripHyphen() {
        // Spec: W-2, W-9
        val en = dict(
            "fast" to 6000,
            "track" to 6000,
            "up" to 7000,
            "to" to 7000,
            "date" to 6000,
            "board" to 6000,
            "co-op" to 5000,
            "glooped" to 5000,
            "gloop" to 5000
        )
        assertEquals("fast-track", en.en("fast-trcak").spaceWord)
        val valid = en.en("fast-track")
        assertTrue(valid.typedIsWord)
        assertEquals(-1, valid.spaceIndex)
        assertEquals("up-to-date", en.en("up-to-datr").spaceWord)
        val inDict = en.en("co-op")
        assertTrue(inDict.typedIsWord)
        assertEquals(-1, inDict.spaceIndex)

        // Trailing hyphen offers nothing and never strips the hyphen.
        val trailing = en.en("fast-")
        assertTrue(trailing.candidates.isEmpty())
        assertEquals(-1, trailing.spaceIndex)
        val unknownTrailing = en.en("zxq-")
        assertTrue(unknownTrailing.candidates.isEmpty())
        assertEquals(-1, unknownTrailing.spaceIndex)

        // Non-word prefix never has its hyphen removed by Space, and multi-hyphen words never lose one.
        assertNull(en.en("glo-op").spaceWord)
        val multi = dict("a-bc" to 6000)
        assertNull(multi.en("a-b-c").spaceWord)
        // First-letter drop rule still applies to the segment after the hyphen.
        assertEquals(-1, en.en("fast-gboard").spaceIndex)
        // Whole-dictionary hyphenated entries win over segment splitting even when each part is a word.
        val fr = dict(
            "peut" to 6000,
            "etr" to 4000,
            "être" to 6500,
            "peut-être" to 6200,
            "la" to 7000,
            "bas" to 6000,
            "là-bas" to 6000,
            "vis" to 5500,
            "a" to 7000,
            "vis-à-vis" to 5500,
            "école" to 6000
        )
        assertEquals("là-bas", fr.fr("la-bas").spaceWord)
        assertEquals("vis-à-vis", fr.fr("vis-a-vis").spaceWord)
        assertEquals("peut-être", fr.fr("peut-etr").spaceWord)
        assertEquals("peut-l'école", fr.fr("peut-l'ecole").spaceWord)
    }

    @Test
    fun aSwapOfAShortWordIsFound() {
        // Spec: W-1
        val p = dict("of" to 7400, "to" to 7400, "my" to 6900)
        for ((typed, word) in listOf("fo" to "of", "ot" to "to", "ym" to "my")) {
            val c = p.en(typed).candidates.first { it.word == word }
            assertEquals(typed, Kind.CORRECTION, c.kind)
            assertEquals(typed, TuningConfig.TRANSPOSE, c.cost, 1e-9)
            assertEquals(typed, word, p.en(typed).spaceWord)
        }
    }

    @Test
    fun aBouncedFirstKeyIsFixed() {
        // Spec: W-9
        val p = dict("the" to 7700, "what" to 6500, "hello" to 5800, "bonjour" to 5500)
        assertEquals("the", p.en("tthe").spaceWord)
        assertEquals("what", p.en("wwhat").spaceWord)
        assertEquals("hello", p.en("hhello").spaceWord)
        assertEquals("Hello", p.en("Hhello").spaceWord)
        assertEquals("bonjour", p.en("bbonjour").spaceWord)
    }

    @Test
    fun theFirstLetterIsNotDroppedWithAnotherSlipOrAfterAnElision() {
        // Spec: W-9
        val en = dict("friend" to 6000, "because" to 6500, "board" to 6000)
        for ((typed, word) in listOf("wfreind" to "friend", "tbecuase" to "because", "gboard" to "board")) {
            val s = en.en(typed)
            assertTrue(typed, word in s.words)
            assertNull(typed, s.spaceWord)
        }
        val fr = dict("école" to 6000)
        assertTrue("l'école" in fr.fr("l'xecole").words)
        assertNull(fr.fr("l'xecole").spaceWord)
        assertEquals("l'école", fr.fr("l'eecole").spaceWord)
        // A letter dropped further in is a slip like any other.
        assertEquals("friend", en.en("frwiend").spaceWord)
    }

    @Test
    fun aTokenLongerThanAnyWordGetsNoSuggestions() {
        // Spec: W-8
        val longest = "ab".repeat(PersonalWords.MAX_LETTERS / 2)
        val p = dict(longest to 5000)
        assertEquals(longest, p.en(longest.dropLast(1)).words.first())
        assertTrue(p.en(longest).typedIsWord)
        assertEquals(Suggestions.EMPTY, p.en(longest + "a"))
    }

    @Test
    fun lettersMissingOrAddedInARowAreFoundWithinTheBudget() {
        // Spec: W-1, W-8
        // Two far letters more or less fit the budget of a long word (2.3); three do not.
        val p = dict("maintenant" to 6000)
        fun cost(typed: String) = p.en(typed).candidates.firstOrNull { it.kind == Kind.CORRECTION }?.cost
        assertEquals(2.0, cost("intenant")!!, 1e-9)
        assertEquals(2.0, cost("maintena")!!, 1e-9)
        assertEquals(2.0, cost("pzmaintenant")!!, 1e-9)
        assertNull(cost("ntenant"))
        // Doubled letters are the cheapest shift: five of them still fit.
        val doubled = dict("aabbccddeefg" to 6000).en("abcdefg").candidates.single()
        assertEquals(5 * TuningConfig.DELETE_DOUBLE, doubled.cost, 1e-9)
        val once = dict("abcdefg" to 6000).en("aabbccddeefg").candidates.single()
        assertEquals(5 * TuningConfig.INSERT_DOUBLE, once.cost, 1e-9)
    }

    @Test
    fun theAcuteKeyOfBepoCountsAsE() {
        // Spec: K-19, W-1
        val bepo = KeyGeometry.centers(KeyLayouts.BEPO)
        val p = dict("école" to 5700)
        // "b" is next to "é" and far from "e".
        val s = p.suggest("bcole", taps("bcole", bepo), bepo, elision = true)
        assertEquals("école", s.spaceWord)
        assertEquals(TuningConfig.SUB_NEAR, s.candidates.first().cost, 1e-6)
        // The "e" key's own neighbours still count, and layouts without "é" only have those.
        assertEquals(TuningConfig.SUB_NEAR, p.suggest("ccole", taps("ccole", bepo), bepo, elision = true).candidates.first().cost, 1e-6)
        assertTrue(p.fr("bcole").candidates.none { it.cost < 1.0 })
    }
}
