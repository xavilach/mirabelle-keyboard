package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DeterministicPredictorTest {

    private lateinit var enPredictor: DeterministicPredictor
    private lateinit var frPredictor: DeterministicPredictor

    @Before
    fun setUp() {
        enPredictor = DeterministicPredictor().apply {
            loadDictionary(
                listOf(
                    WordEntry("tomorrow", 9000),
                    WordEntry("don't", 8500),
                    WordEntry("tried", 7000),
                    WordEntry("I", 9900),
                    WordEntry("slower", 5000),
                    WordEntry("good", 8000),
                    WordEntry("home", 7800),
                    WordEntry("goodness", 3000)
                )
            )
        }

        frPredictor = DeterministicPredictor().apply {
            loadDictionary(
                listOf(
                    WordEntry("aujourd'hui", 9200),
                    WordEntry("école", 8800),
                    WordEntry("déjà", 8600),
                    WordEntry("mais", 9500),
                    WordEntry("c'est", 9400),
                    WordEntry("j'ai", 9100),
                    WordEntry("peut-être", 7500)
                )
            )
        }
    }

    @Test
    fun isWordIsExactSoUnaccentedTypingIsNotAWord() {
        // Spec: W-2, W-3
        assertTrue(frPredictor.isWord("école"))
        assertTrue(frPredictor.isWord("École"))
        assertTrue(!frPredictor.isWord("ecole")) // Space may correct this to "école"
        assertTrue(enPredictor.isWord("don't"))
        assertTrue(!enPredictor.isWord("dont"))
    }

    @Test
    fun nextLettersRankedByBestWordAndIgnoreAccents() {
        // Spec: K-7
        // good 8000 / goodness 3000 after "goo" -> only 'd'; after "go" -> 'o'
        assertEquals(listOf('d'), enPredictor.nextLetters("goo"))
        assertEquals(listOf('o'), enPredictor.nextLetters("go"))
        assertEquals(listOf('c'), frPredictor.nextLetters("e")) // école via accent-free index
        assertTrue(enPredictor.nextLetters("zzz").isEmpty())
    }

    @Test
    fun swipeFindsWordFromGesturePath() {
        // Spec: K-2
        val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        val centers = HashMap<Char, Pair<Float, Float>>()
        rows.forEachIndexed { r, row ->
            row.forEachIndexed { i, c -> centers[c] = (50f + i * 100f + r * 50f) to (50f + r * 100f) }
        }
        val predictor = DeterministicPredictor().apply {
            loadDictionary(
                listOf(
                    WordEntry("hello", 5000),
                    WordEntry("help", 5200),
                    WordEntry("hell", 4000),
                    WordEntry("hole", 4500),
                    WordEntry("halo", 3000),
                    WordEntry("world", 5000)
                )
            )
        }
        fun gesture(word: String): List<Pair<Float, Float>> {
            val pts = ArrayList<Pair<Float, Float>>()
            val keys = word.map { centers.getValue(it) }
            for (k in 1 until keys.size) {
                for (t in 0 until 10) {
                    val f = t / 10f
                    // a little wobble so it is not a perfect key-to-key line
                    pts.add(
                        (keys[k - 1].first + f * (keys[k].first - keys[k - 1].first) + 12f) to
                            (keys[k - 1].second + f * (keys[k].second - keys[k - 1].second) - 8f)
                    )
                }
            }
            pts.add(keys.last())
            return pts
        }
        assertEquals("hello", predictor.predictSwipe(gesture("helo"), centers, 100f).firstOrNull())
        assertEquals("world", predictor.predictSwipe(gesture("world"), centers, 100f).firstOrNull())
        assertEquals("help", predictor.predictSwipe(gesture("help"), centers, 100f).firstOrNull())
    }

    private val qwerty = KeyGeometry.centers(KeyLayouts.QWERTY)
    private val azerty = KeyGeometry.centers(KeyLayouts.AZERTY)

    private fun taps(typed: String, centers: KeyCenters) =
        typed.map { c -> centers[c.lowercaseChar()].let { KeyTouch(it?.first ?: Float.NaN, it?.second ?: Float.NaN, c) } }

    private fun en(typed: String) = enPredictor.suggest(typed, taps(typed, qwerty), qwerty, elision = false)
    private fun fr(typed: String) = frPredictor.suggest(typed, taps(typed, azerty), azerty, elision = true)

    @Test
    fun frenchAccentNormalizationFindsAccentedWords() {
        // Spec: W-2
        assertEquals("école", fr("ecole").spaceWord)
        assertEquals("l'école", fr("l'ecole").spaceWord)
        assertEquals("qu'école", fr("qu'ecole").spaceWord)
    }

    @Test
    fun apostropheFreeContractionIndexingWorks() {
        // Spec: W-2
        assertEquals("don't", en("dont").spaceWord)
        assertEquals("aujourd'hui", fr("aujourdhui").spaceWord)
    }

    @Test
    fun neighbourKeyIsCheaperThanFarKey() {
        // Spec: W-1
        // "tomorroe": e is next to w.
        assertEquals("tomorrow", en("tomorroe").spaceWord)
    }

    @Test
    fun tapBetweenTwoKeysCountsForBoth() {
        // Spec: W-1
        // Real case from the phone: "multipke" typed for "multiple", the tap on the k/l border.
        val predictor = DeterministicPredictor().apply {
            loadDictionary(listOf(WordEntry("multiple", 4000), WordEntry("multi", 3000), WordEntry("multiply", 2000)))
        }
        val touches = taps("multipke", qwerty).toMutableList()
        val k = qwerty.getValue('k')
        val l = qwerty.getValue('l')
        touches[6] = KeyTouch((k.first + l.first) / 2f + 0.1f, k.second, 'k')
        assertEquals("multiple", predictor.suggest("multipke", touches, qwerty, false).spaceWord)
    }

    @Test
    fun droppedLetterAndTranspositionAreFound() {
        // Spec: W-1
        assertEquals("Aujourd'hui", fr("Aujordhui").spaceWord)
        assertEquals("slower", en("slwoer").spaceWord)
    }

    @Test
    fun splitChipsForMissingSpace() {
        // Spec: W-5
        assertTrue("I tried" in en("ibtried").words)
        assertTrue("mais c'est" in fr("maisnc'est").words)
    }

    @Test
    fun realWordIsNeverCorrectedOnSpace() {
        // Spec: W-3
        assertEquals(-1, en("good").spaceIndex)
        assertEquals(-1, en("home").spaceIndex)
    }

    @Test
    fun completionsAreOfferedButNotAppliedBySpace() {
        // Spec: W-3
        val s = en("goodne")
        assertTrue("goodness" in s.words)
        assertEquals(-1, s.spaceIndex)
    }

    @Test
    fun capsArePreserved() {
        // Spec: W-11
        assertEquals("TOMORROW", en("TOMORROE").spaceWord)
        assertEquals("Tomorrow", en("Tomorroe").spaceWord)
    }

    @Test
    fun mergeJoinsAWordSplitByASpace() {
        // Spec: W-5
        assertEquals("aujourd'hui", frPredictor.mergeWith("aujourd", "hui"))
        assertEquals(null, enPredictor.mergeWith("good", "home"))
    }

    @Test
    fun nextLetterProbabilitiesFavourTheLikelyLetter() {
        // Spec: K-7
        val p = enPredictor.nextLetterProbabilities("go")
        // good 8000 and goodness 3000 both continue with 'o'.
        assertTrue(p.getValue('o') > 0.99)
        val q = enPredictor.nextLetterProbabilities("good")
        // "good" itself is far likelier than "goodness": 'n' gets little.
        assertTrue(q.getValue('n') < 0.01)
        assertTrue(enPredictor.nextLetterProbabilities("zzz").isEmpty())
    }

    @Test
    fun lowerCaseIBecomesCapitalOnSpace() {
        // Spec: W-3
        val centers = KeyGeometry.centers(KeyLayouts.QWERTY)
        val s = enPredictor.suggest("i", emptyList(), centers, elision = false)
        assertEquals("I", s.spaceWord)
        // Typed as the dictionary has it: nothing to do.
        assertEquals(null, enPredictor.suggest("I", emptyList(), centers, elision = false).spaceWord)
        // A word the dictionary has in lower case is never recased.
        assertEquals(null, enPredictor.suggest("good", emptyList(), centers, elision = false).spaceWord)
    }

    @Test
    fun spaceKeepsWordsOfTheOtherLanguage() {
        // Spec: W-9
        val centers = KeyGeometry.centers(KeyLayouts.QWERTY)
        enPredictor.isForeignWord = { frPredictor.isWordWithElision(it, elision = true) }
        // "mais" would be a fine slip for nothing here, but it is French: Space keeps it.
        assertEquals(null, enPredictor.suggest("mais", emptyList(), centers, elision = false).spaceWord)
        // Never drop a typed apostrophe.
        assertEquals(null, enPredictor.suggest("j'ai", emptyList(), centers, elision = false).spaceWord)
    }

    @Test
    fun spaceNeverTakesAwayATypedAccent() {
        // Spec: W-9
        val words = listOf(WordEntry("a", 7000), WordEntry("été", 6000), WordEntry("après", 6500))
        val p = DeterministicPredictor().apply { loadDictionary(words) }
        val centers = KeyGeometry.centers(KeyLayouts.QWERTY)
        assertEquals(null, p.suggest("â", emptyList(), centers, elision = false).spaceWord)
        // A slip that keeps the typed accent is still fixed.
        assertEquals("été", p.suggest("éte", emptyList(), centers, elision = false).spaceWord)
        assertEquals("après", p.suggest("aprés", emptyList(), centers, elision = false).spaceWord)
    }

    @Test
    fun spaceNeverDropsTheFirstLetter() {
        // Spec: W-9
        val p = DeterministicPredictor().apply { loadDictionary(listOf(WordEntry("board", 6000), WordEntry("think", 6500))) }
        val centers = KeyGeometry.centers(KeyLayouts.QWERTY)
        assertEquals(null, p.suggest("gboard", emptyList(), centers, elision = false).spaceWord)
        // A wrong first letter is still a slip Space fixes.
        assertEquals("think", p.suggest("rhink", emptyList(), centers, elision = false).spaceWord)
    }
}
