package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The personal dictionary: when a word is learnt, what it does, and the file (W-16 to W-19). */
class PersonalWordsTest {

    private val dictionary = setOf("plom", "the", "école")
    private val isWord: (String) -> Boolean = { it.lowercase() in dictionary }

    private fun PersonalWords.commit(token: String, how: Commit, field: Long = 1L, elision: Boolean = false) =
        committed(token, how, field, elision, isWord)

    private val qwerty = KeyGeometry.centers(KeyLayouts.QWERTY)

    private fun taps(typed: String) =
        typed.map { c -> qwerty.getValue(c.lowercaseChar()).let { KeyTouch(it.first, it.second, c) } }

    private fun predictor(vararg words: Pair<String, Int>) =
        DeterministicPredictor().apply { loadDictionary(words.map { WordEntry(it.first, it.second) }) }

    @Test
    fun undoingSpacesCorrectionLearnsTheWordAtOnce() {
        // Spec: W-16
        val p = PersonalWords()
        assertEquals(Learnt("aib", "undo"), p.commit("aib", Commit.UNDONE))
        assertTrue(p.contains("aib"))
        assertTrue(p.contains("AIB"))
        assertEquals(listOf("aib"), p.words)
    }

    @Test
    fun theTypedChipLearnsTheWordAtOnce() {
        // Spec: W-16
        val p = PersonalWords()
        assertEquals(Learnt("mirabelle", "typed_chip"), p.commit("mirabelle", Commit.TYPED_CHIP))
        assertEquals(listOf("mirabelle"), p.words)
    }

    @Test
    fun aPlainWordIsLearntInTheThirdDifferentField() {
        // Spec: W-16
        val p = PersonalWords()
        assertNull(p.commit("aib", Commit.PLAIN, field = 10L))
        assertNull(p.commit("aib", Commit.PLAIN, field = 10L))
        assertNull(p.commit("aib", Commit.PLAIN, field = 10L))
        assertNull(p.commit("aib", Commit.PLAIN, field = 20L))
        assertEquals(listOf("aib"), p.counted)
        assertFalse(p.contains("aib"))
        assertEquals(Learnt("aib", "repeat"), p.commit("aib", Commit.PLAIN, field = 30L))
        assertTrue(p.contains("aib"))
        assertEquals(emptyList<String>(), p.counted)
        assertEquals(3, TuningConfig.LEARN_REPEAT_FIELDS)
    }

    @Test
    fun aWordAlreadyLearntIsNotLearntAgain() {
        // Spec: W-16
        val p = PersonalWords()
        p.commit("aib", Commit.UNDONE)
        assertNull(p.commit("aib", Commit.UNDONE))
        assertNull(p.commit("Aib", Commit.TYPED_CHIP))
        assertNull(p.commit("aib", Commit.PLAIN))
        assertEquals(emptyList<String>(), p.counted)
    }

    @Test
    fun aDictionaryWordIsNeverLearnt() {
        // Spec: W-16
        val p = PersonalWords()
        assertNull(p.commit("plom", Commit.UNDONE))
        assertNull(p.commit("The", Commit.TYPED_CHIP))
        assertNull(p.commit("école", Commit.PLAIN))
        assertEquals(emptyList<String>(), p.words)
        assertEquals(emptyList<String>(), p.counted)
    }

    @Test
    fun onlyWordsOfLettersAreLearnt() {
        // Spec: W-16
        val p = PersonalWords()
        for (token in listOf("a", "x", "b2b", "h4x", "1st", "--", "'ok", "ok'", "-ok", "a.b", "a b", "😀", "", "  ")) {
            assertNull(token, p.commit(token, Commit.UNDONE))
        }
        assertEquals(Learnt("ok", "undo"), p.commit("ok", Commit.UNDONE))
        assertEquals(Learnt("y'all", "undo"), p.commit("y'all", Commit.UNDONE))
        assertEquals(Learnt("roll-up", "undo"), p.commit("roll-up", Commit.UNDONE))
        assertEquals(Learnt("o'neil", "undo"), p.commit("o’neil", Commit.UNDONE))
        assertNull(p.commit("a".repeat(PersonalWords.MAX_LETTERS + 1), Commit.UNDONE))
        assertEquals("b".repeat(PersonalWords.MAX_LETTERS), PersonalWords.learnable("b".repeat(PersonalWords.MAX_LETTERS), false))
    }

    @Test
    fun aFrenchElisionIsLeftOut() {
        // Spec: W-16
        assertEquals("aib", PersonalWords.learnable("l'aib", elision = true))
        assertEquals("aib", PersonalWords.learnable("qu’aib", elision = true))
        assertEquals("aib", PersonalWords.learnable("jusqu'aib", elision = true))
        assertEquals("aib", PersonalWords.learnable("quoiqu'aib", elision = true))
        assertEquals("l'aib", PersonalWords.learnable("l'aib", elision = false))
        assertEquals("y'all", PersonalWords.learnable("y'all", elision = true))
        assertNull(PersonalWords.learnable("l'a", elision = true))
        val p = PersonalWords()
        assertEquals(Learnt("aib", "undo"), p.commit("d'aib", Commit.UNDONE, elision = true))
        // "l'école": the word after the elision is a dictionary word.
        assertNull(p.commit("l'école", Commit.UNDONE, elision = true))
    }

    @Test
    fun aCapitalOnTheFirstLetterOnlyIsDropped() {
        // Spec: W-17
        assertEquals("aib", PersonalWords.learnable("Aib", elision = false))
        assertEquals("iPhone", PersonalWords.learnable("iPhone", elision = false))
        assertEquals("NASA", PersonalWords.learnable("NASA", elision = false))
        assertEquals("McDo", PersonalWords.learnable("McDo", elision = false))
        assertEquals("aib", PersonalWords.learnable(" aib ", elision = false))
        // A word added in Settings keeps the spelling typed there.
        assertEquals("Zed", PersonalWords.learnable("Zed", elision = false, keepCase = true))
        assertEquals("Zed", PersonalWords().add("Zed"))
    }

    @Test
    fun countsAreKeptForTheNewestWordsOnly() {
        // Spec: W-16
        val p = PersonalWords()
        val max = TuningConfig.LEARN_PENDING_MAX
        assertEquals(200, max)
        p.commit("zzfirst", Commit.PLAIN, field = 1L)
        for (i in 0 until max - 1) p.commit("zz" + word(i), Commit.PLAIN, field = 1L)
        assertEquals(max, p.counted.size)
        assertEquals("zzfirst", p.counted.first())
        // Counting a word again makes it the newest.
        p.commit("zzfirst", Commit.PLAIN, field = 2L)
        assertEquals("zzfirst", p.counted.last())
        p.commit("zznew", Commit.PLAIN, field = 1L)
        assertEquals(max, p.counted.size)
        assertFalse("zz" + word(0) in p.counted)
        assertTrue("zzfirst" in p.counted)
        // The oldest was dropped: it starts again from one field.
        p.commit("zz" + word(0), Commit.PLAIN, field = 2L)
        assertNull(p.commit("zz" + word(0), Commit.PLAIN, field = 3L))
        assertEquals(Learnt("zzfirst", "repeat"), p.commit("zzfirst", Commit.PLAIN, field = 3L))
    }

    private fun word(i: Int) = "${'a' + i / 26}${'a' + i % 26}"

    @Test
    fun wordsCanBeAddedForgottenAndCleared() {
        // Spec: W-18
        val p = PersonalWords()
        assertEquals("Zed", p.add("Zed"))
        assertEquals("mirabelle", p.add("mirabelle"))
        assertNull(p.add("Mirabelle"))
        assertNull(p.add("x"))
        assertEquals("l'aib", p.add("l'aib"))
        assertEquals(listOf("l'aib", "mirabelle", "Zed"), p.words)
        assertTrue(p.forget("MIRABELLE"))
        assertFalse(p.forget("mirabelle"))
        assertEquals(listOf("l'aib", "Zed"), p.words)
        p.commit("zork", Commit.PLAIN)
        p.clear()
        assertEquals(emptyList<String>(), p.words)
        assertEquals(emptyList<String>(), p.counted)
    }

    @Test
    fun wordsAreListedAToZ() {
        // Spec: W-18
        val p = PersonalWords()
        for (w in listOf("zork", "Bob", "aib", "bob")) p.add(w)
        assertEquals(listOf("aib", "Bob", "zork"), p.words)
        p.add("BOBO")
        p.add("Bobo2")
        p.add("Ab")
        assertEquals(listOf("Ab", "aib", "Bob", "BOBO", "zork"), p.words)
    }

    @Test
    fun theFileKeepsWordsAndCounts() {
        // Spec: W-19
        val p = PersonalWords()
        p.commit("aib", Commit.UNDONE)
        p.add("iPhone")
        p.commit("zork", Commit.PLAIN, field = 5L)
        p.commit("zork", Commit.PLAIN, field = 7L)
        p.commit("blip", Commit.PLAIN, field = 6L)
        val text = p.serialize()
        assertEquals("learnt\taib\nlearnt\tiPhone\ntyped\tzork\t5,7\ntyped\tblip\t6\n", text)
        val q = PersonalWords.parse(text)
        assertEquals(p.words, q.words)
        assertEquals(listOf("zork", "blip"), q.counted)
        assertEquals(text, q.serialize())
        // Counts carry over: a third field learns it.
        assertEquals(Learnt("zork", "repeat"), q.committed("zork", Commit.PLAIN, 9L, false, isWord))
    }

    @Test
    fun aLineThatCannotBeReadIsSkipped() {
        // Spec: W-19
        val text = listOf(
            "learnt\taib",
            "learnt",
            "learnt\tb2b",
            "learnt\tok\textra",
            "typed\tzork",
            "typed\tzork\tx,y",
            "typed\tblip\t4,x,4",
            "typed\taib\t3",
            "other\tword",
            "",
            "learnt\tZork",
            "learnt\tzork"
        ).joinToString("\n")
        val p = PersonalWords.parse(text)
        assertEquals(listOf("aib", "zork"), p.words)
        // "aib" is learnt, so its count is dropped; "blip" keeps its one readable field.
        assertEquals(listOf("blip"), p.counted)
        assertEquals("learnt\taib\nlearnt\tzork\ntyped\tblip\t4\n", p.serialize())
        assertEquals(listOf("Zork"), PersonalWords.parse("learnt\tZork").words)
        assertEquals(emptyList<String>(), PersonalWords.parse("").words)
    }

    @Test
    fun aFileWithTooManyCountsKeepsTheNewest() {
        // Spec: W-19
        val max = TuningConfig.LEARN_PENDING_MAX
        val text = (0..max).joinToString("\n") { "typed\tzz${word(it)}\t1" }
        val p = PersonalWords.parse(text)
        assertEquals(max, p.counted.size)
        assertEquals("zz" + word(1), p.counted.first())
        assertEquals("zz" + word(max), p.counted.last())
    }

    @Test
    fun aLearntWordIsAWordSoSpaceNeverChangesIt() {
        // Spec: W-17
        val p = predictor("plom" to 5000, "plum" to 5200, "the" to 7000)
        assertEquals("plom", p.suggest("lpom", taps("lpom"), qwerty, elision = false).spaceWord)
        p.setPersonal(listOf("lpom"))
        val s = p.suggest("lpom", taps("lpom"), qwerty, elision = false)
        assertTrue(s.typedIsWord)
        assertNull(s.spaceWord)
        assertTrue(p.isWord("lpom"))
        assertTrue(p.isPersonal("LPOM"))
        assertEquals(TuningConfig.PERSONAL_FREQ, p.frequency("lpom"))
        assertEquals(4500, TuningConfig.PERSONAL_FREQ)
    }

    @Test
    fun aLearntWordIsOfferedAsACorrectionCompletionAndSwipe() {
        // Spec: W-17
        val p = predictor("the" to 7000, "mirror" to 3000)
        p.setPersonal(listOf("mirabelle", "iPhone"))
        // A completion.
        assertTrue("mirabelle" in p.suggest("mirab", taps("mirab"), qwerty, elision = false).words)
        // A correction, applied by Space.
        val typo = p.suggest("mirabelel", taps("mirabelel"), qwerty, elision = false)
        assertEquals("mirabelle", typo.spaceWord)
        // Its own spelling, with the case typed applied as for any word.
        assertEquals("iPhone", p.suggest("iphonr", taps("iphonr"), qwerty, elision = false).words.first())
        assertEquals("Mirabelle", p.suggest("Mirab", taps("Mirab"), qwerty, elision = false).words.first())
        // A swiped word.
        val path = "mirabelle".map { qwerty.getValue(it) }
        assertEquals("mirabelle", p.predictSwipe(path, qwerty, 1f).first())
    }

    @Test
    fun aDictionaryWordKeepsItsOwnFrequency() {
        // Spec: W-17
        val p = predictor("plom" to 5000)
        p.setPersonal(listOf("Plom", "aib"))
        assertEquals(5000, p.frequency("plom"))
        assertFalse(p.isPersonal("plom"))
        assertTrue(p.isPersonal("aib"))
        assertEquals(1, p.suggest("pl", taps("pl"), qwerty, elision = false).words.count { it.equals("plom", ignoreCase = true) })
    }

    @Test
    fun newPersonalWordsReplaceTheOldOnesAndSurviveADictionaryLoad() {
        // Spec: W-17
        val p = predictor("the" to 7000)
        p.setPersonal(listOf("aib"))
        p.setPersonal(listOf("aib"))
        assertTrue(p.isWord("aib"))
        p.setPersonal(listOf("zork"))
        assertFalse(p.isWord("aib"))
        assertTrue(p.isWord("zork"))
        p.loadDictionary(listOf(WordEntry("hello", 5000)))
        assertTrue(p.isWord("zork"))
        assertTrue(p.isWord("hello"))
        assertFalse(p.isWord("the"))
        p.setPersonal(emptyList())
        assertFalse(p.isWord("zork"))
        assertFalse(p.isPersonal("zork"))
    }

    @Test
    fun withBothLanguagesALearntWordCountsForNeither() {
        // Spec: W-17, L-2
        val en = predictor("the" to 7000, "is" to 6800, "good" to 6000)
        val fr = predictor("le" to 7000, "est" to 6800, "bon" to 5800)
        en.setPersonal(listOf("aib"))
        fr.setPersonal(listOf("aib"))
        val auto = AutoLanguage(en, fr)
        assertEquals(0, auto.lean(listOf("aib", "aib", "aib")))
        assertEquals(auto.lean(listOf("the")), auto.lean(listOf("the", "aib")))
    }

    @Test
    fun aWordOfOneDictionaryIsNotAddedToTheOther() {
        // Spec: W-17, L-2
        val en = predictor("the" to 7000, "meeting" to 5000)
        val fr = predictor("le" to 7000, "abeilles" to 3900)
        val words = listOf("Abeilles", "meeting", "aib")
        en.setPersonal(words, other = fr)
        fr.setPersonal(words, other = en)
        assertFalse(en.isWord("abeilles"))
        assertEquals(3900, fr.frequency("abeilles"))
        assertFalse(fr.isWord("meeting"))
        assertTrue(en.isPersonal("aib"))
        assertTrue(fr.isPersonal("aib"))
        val auto = AutoLanguage(en, fr)
        assertEquals(1, auto.lean(listOf("abeilles")))
        assertTrue(auto.suggest("abeilles", taps("abeilles"), qwerty, emptyList(), null, baseFrench = false).french)
        // A personal word of the other language's overlay is no reason to leave it out.
        en.setPersonal(listOf("aib", "zork"), other = fr)
        assertTrue(en.isPersonal("aib"))
    }
}
