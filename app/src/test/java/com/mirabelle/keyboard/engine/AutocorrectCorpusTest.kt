package com.mirabelle.keyboard.engine

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test

/**
 * Regression corpus: common real typos typed on the real
 * keyboard geometry, checked against the full generated dictionaries. CI generates them before
 * the tests; with the small seed files in the repo this test is skipped.
 *
 * Each case says what Space should do:
 *  - [Expect.SPACE]: Space applies [Case.expected].
 *  - [Expect.CHIP]: [Case.expected] is offered in the first 4 chips (Space may do nothing).
 *  - [Expect.KEEP]: the typed word is a real word; Space must keep it.
 *
 * Add every typo the usage log shows was missed (`undo_accept`, `keep_typed`, a retype).
 */
class AutocorrectCorpusTest {

    enum class Expect { SPACE, CHIP, KEEP }
    data class Case(val typed: String, val expected: String, val expect: Expect)

    companion object {
        private var en: DeterministicPredictor? = null
        private var fr: DeterministicPredictor? = null
        private val enCenters = KeyGeometry.centers(KeyLayouts.QWERTY)
        private val frCenters = KeyGeometry.centers(KeyLayouts.AZERTY)

        private fun load(name: String): DeterministicPredictor? {
            val dirs = listOfNotNull(System.getenv("MIRABELLE_DICT_DIR"), "src/main/res/raw", "app/src/main/res/raw")
            val file = dirs.map { File(it, name) }.firstOrNull { it.exists() } ?: return null
            val entries = file.readLines().mapNotNull { line ->
                val parts = line.split('\t')
                parts.getOrNull(1)?.trim()?.toIntOrNull()?.let { WordEntry(parts[0].trim(), it) }
            }
            if (entries.size < 5000) return null
            return DeterministicPredictor().apply { loadDictionary(entries) }
        }

        @BeforeClass
        @JvmStatic
        fun setUp() {
            en = load("en_words.txt")
            fr = load("fr_words.txt")
            val e = en
            val f = fr
            if (e != null && f != null) {
                e.isForeignWord = { f.isWordWithElision(it, elision = true) }
                f.isForeignWord = { e.isWord(it) }
            }
        }

        val EN = listOf(
            // Missed letters, wrong keys and missing spaces
            Case("tomorroe", "tomorrow", Expect.SPACE),
            Case("wothoit", "without", Expect.SPACE),
            Case("emenbered", "remembered", Expect.SPACE),
            Case("ibtried", "I tried", Expect.CHIP),
            Case("dont", "don't", Expect.SPACE),
            // Neighbour keys
            Case("tje", "the", Expect.SPACE),
            Case("thw", "the", Expect.SPACE),
            Case("goung", "going", Expect.SPACE),
            Case("multipke", "multiple", Expect.SPACE),
            Case("pleasr", "please", Expect.SPACE),
            Case("woek", "work", Expect.SPACE),
            Case("lofe", "life", Expect.SPACE),
            Case("thinl", "think", Expect.SPACE),
            // Swaps, missing, extra, doubled letters
            Case("teh", "the", Expect.SPACE),
            Case("taht", "that", Expect.SPACE),
            Case("jsut", "just", Expect.SPACE),
            Case("knwo", "know", Expect.SPACE),
            Case("becuase", "because", Expect.SPACE),
            Case("slwoer", "slower", Expect.SPACE),
            Case("tomorow", "tomorrow", Expect.SPACE),
            Case("realy", "really", Expect.SPACE),
            Case("whcih", "which", Expect.SPACE),
            Case("wiht", "with", Expect.SPACE),
            Case("probaly", "probably", Expect.SPACE),
            Case("diferent", "different", Expect.SPACE),
            Case("untill", "until", Expect.SPACE),
            Case("recieve", "receive", Expect.SPACE),
            Case("beleive", "believe", Expect.SPACE),
            Case("definately", "definitely", Expect.CHIP),
            Case("becaus", "because", Expect.SPACE),
            Case("abotu", "about", Expect.SPACE),
            Case("peopel", "people", Expect.SPACE),
            Case("somethign", "something", Expect.SPACE),
            Case("anythin", "anything", Expect.SPACE),
            Case("thanls", "thanks", Expect.SPACE),
            // Missing space
            Case("ofthe", "of the", Expect.CHIP),
            Case("inthe", "in the", Expect.CHIP),
            // Real words: Space keeps them
            Case("the", "the", Expect.KEEP),
            Case("form", "form", Expect.KEEP),
            Case("its", "its", Expect.KEEP),
            Case("well", "well", Expect.KEEP),
            Case("lose", "lose", Expect.KEEP),
            Case("updater", "updater", Expect.KEEP),
            Case("bepo", "bepo", Expect.KEEP),
            // Caps
            Case("TEH", "THE", Expect.SPACE),
            Case("Teh", "The", Expect.SPACE),
            // Held out: added after tuning, to check the numbers above are not overfitted.
            Case("yuo", "you", Expect.SPACE),
            Case("woudl", "would", Expect.SPACE),
            Case("shoudl", "should", Expect.SPACE),
            Case("evrything", "everything", Expect.SPACE),
            Case("tonigth", "tonight", Expect.SPACE),
            Case("messgae", "message", Expect.SPACE),
            Case("hpw", "how", Expect.SPACE),
            // "ne" for "me": "ne" is not an English word.
            Case("ne", "me", Expect.CHIP),
            Case("wjat", "what", Expect.SPACE),
            Case("finr", "fine", Expect.SPACE),
            Case("togehter", "together", Expect.SPACE),
            // Words wordfreq lacks and the other language must not touch
            Case("refactor", "refactor", Expect.KEEP),
            Case("uppercase", "uppercase", Expect.KEEP),
            Case("qwerty", "qwerty", Expect.KEEP),
            Case("gboard", "gboard", Expect.KEEP),
            Case("J'ai", "J'ai", Expect.KEEP),
            Case("i", "I", Expect.SPACE),
            Case("i'm", "I'm", Expect.SPACE)
        )

        val FR = listOf(
            // Missed letters, wrong keys and missing spaces
            Case("szns", "sans", Expect.CHIP),
            Case("d'zrreurs", "d'erreurs", Expect.SPACE),
            Case("faot", "faut", Expect.SPACE),
            Case("maisnc'est", "mais c'est", Expect.CHIP),
            Case("Aujordhui", "Aujourd'hui", Expect.SPACE),
            Case("ecrire", "écrire", Expect.SPACE),
            Case("penible", "pénible", Expect.SPACE),
            Case("l'ecole", "l'école", Expect.SPACE),
            Case("ca", "ça", Expect.SPACE),
            Case("jlai", "j'ai", Expect.CHIP),
            // Accents and apostrophes
            Case("tres", "très", Expect.SPACE),
            Case("deja", "déjà", Expect.SPACE),
            Case("francais", "français", Expect.SPACE),
            Case("probleme", "problème", Expect.SPACE),
            Case("quelquun", "quelqu'un", Expect.SPACE),
            Case("aujourdhui", "aujourd'hui", Expect.SPACE),
            Case("cest", "c'est", Expect.SPACE),
            Case("etre", "être", Expect.SPACE),
            // Neighbour keys (AZERTY)
            Case("bonjoue", "bonjour", Expect.SPACE),
            Case("merxi", "merci", Expect.SPACE),
            Case("demaon", "demain", Expect.SPACE),
            Case("beaucoip", "beaucoup", Expect.SPACE),
            Case("mainyenant", "maintenant", Expect.SPACE),
            Case("qussi", "aussi", Expect.SPACE),
            Case("zvec", "avec", Expect.SPACE),
            // Swaps, missing, extra
            Case("vraiemnt", "vraiment", Expect.SPACE),
            Case("maintenat", "maintenant", Expect.SPACE),
            Case("toujour", "toujours", Expect.SPACE),
            Case("pourquoii", "pourquoi", Expect.SPACE),
            Case("comme", "comme", Expect.KEEP),
            Case("dnas", "dans", Expect.SPACE),
            Case("aprés", "après", Expect.SPACE),
            // Missing space
            Case("cestla", "c'est la", Expect.CHIP),
            // Real words: Space keeps them
            Case("ou", "ou", Expect.KEEP),
            Case("sur", "sur", Expect.KEEP),
            Case("la", "la", Expect.KEEP),
            Case("a", "a", Expect.KEEP),
            Case("du", "du", Expect.KEEP),
            Case("cote", "côté", Expect.CHIP),
            // Held out: added after tuning.
            Case("cpmment", "comment", Expect.SPACE),
            Case("pourauoi", "pourquoi", Expect.SPACE),
            Case("voila", "voilà", Expect.SPACE),
            Case("bisous", "bisous", Expect.KEEP),
            Case("rendez-vous", "rendez-vous", Expect.KEEP),
            Case("anniversiare", "anniversaire", Expect.SPACE),
            Case("travial", "travail", Expect.SPACE),
            Case("ebcore", "encore", Expect.SPACE),
            Case("reponse", "réponse", Expect.SPACE),
            Case("qaund", "quand", Expect.SPACE),
            // More slips, and words of the other language left alone
            Case("plin", "plein", Expect.SPACE),
            Case("rempace", "remplace", Expect.CHIP),
            Case("Remove", "Remove", Expect.KEEP),
            Case("azerty", "azerty", Expect.KEEP)
        )
    }

    private fun touches(typed: String, centers: KeyCenters) =
        typed.map { c ->
            val p = centers[c.lowercaseChar()]
            KeyTouch(p?.first ?: Float.NaN, p?.second ?: Float.NaN, c)
        }

    private data class Result(val case: Case, val ok: Boolean, val got: Suggestions)

    private fun run(p: DeterministicPredictor, cases: List<Case>, centers: KeyCenters, french: Boolean): List<Result> =
        cases.map { c ->
            val s = p.suggest(c.typed, touches(c.typed, centers), centers, elision = french)
            val ok = when (c.expect) {
                Expect.SPACE -> s.spaceWord == c.expected
                Expect.CHIP -> c.expected in s.words.take(TuningConfig.MAX_CHIPS) || s.spaceWord == c.expected
                Expect.KEEP -> s.spaceIndex == -1
            }
            Result(c, ok, s)
        }

    private fun report(lang: String, results: List<Result>): Int {
        val passed = results.count { it.ok }
        println("== $lang: $passed / ${results.size}")
        for (r in results) {
            val mark = if (r.ok) "ok  " else "MISS"
            val space = r.got.spaceWord?.let { "›$it" } ?: "-"
            println(
                "$mark ${r.case.typed.padEnd(
                    12
                )} want ${r.case.expected.padEnd(12)} ${r.case.expect.name.padEnd(5)} space=$space chips=${r.got.words.take(4)}"
            )
        }
        return passed
    }

    @Test
    fun englishCorpus() {
        // Spec: W-1, W-3, Q-2
        val p = en
        assumeTrue("full dictionaries not generated", p != null)
        val results = run(p!!, EN, enCenters, french = false)
        val passed = report("EN", results)
        assertTrue("EN corpus: $passed/${results.size}", passed >= results.size - MAX_MISSES_EN)
        // Never correct a real word.
        assertTrue(results.filter { it.case.expect == Expect.KEEP }.all { it.ok })
    }

    @Test
    fun frenchCorpus() {
        // Spec: W-1, W-3, Q-2
        val p = fr
        assumeTrue("full dictionaries not generated", p != null)
        val results = run(p!!, FR, frCenters, french = true)
        val passed = report("FR", results)
        assertTrue("FR corpus: $passed/${results.size}", passed >= results.size - MAX_MISSES_FR)
        assertTrue(results.filter { it.case.expect == Expect.KEEP }.all { it.ok })
    }

    /** "Aok" with the o tapped near p: the taps say "Apk", so Space must not pick the more frequent "All". */
    @Test
    fun tapsBeatFrequencyOnSpace() {
        // Spec: W-9
        val p = en
        assumeTrue("full dictionaries not generated", p != null)
        val o = enCenters.getValue('o')
        val pk = enCenters.getValue('p')
        val touches = touches("Aok", enCenters).toMutableList()
        touches[1] = KeyTouch(o.first + 0.45f * (pk.first - o.first), o.second, 'o')
        val s = p!!.suggest("Aok", touches, enCenters, elision = false, previous = listOf(NextWordModel.START))
        assertTrue("space=${s.spaceWord}", s.spaceWord == null || s.spaceWord == "Apk")
        assertTrue("Apk offered: ${s.words}", "Apk" in s.words.take(TuningConfig.MAX_CHIPS))
    }

    @Test
    fun lookupIsFast() {
        // Spec: W-8
        val p = fr ?: en
        assumeTrue("full dictionaries not generated", p != null)
        val centers = if (p === fr) frCenters else enCenters
        val words = (if (p === fr) FR else EN).map { it.typed }
        repeat(3) { for (w in words) p!!.suggest(w, touches(w, centers), centers, elision = p === fr) }
        val start = System.nanoTime()
        var count = 0
        repeat(20) {
            for (w in words) {
                for (k in 1..w.length) {
                    val part = w.substring(0, k)
                    p!!.suggest(part, touches(part, centers), centers, elision = p === fr)
                    count++
                }
            }
        }
        val avgMs = (System.nanoTime() - start) / 1e6 / count
        println("average suggest(): %.3f ms over %d calls".format(avgMs, count))
        assertTrue("suggest() too slow: $avgMs ms", avgMs < 2.0)
    }
}

/** Misses allowed before the corpus test fails; lower these as the engine improves. */
private const val MAX_MISSES_EN = 1
private const val MAX_MISSES_FR = 1
