package com.mirabelle.keyboard.engine

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The next-word chain against held-out sentences: how often the next word is in the 3
 * predictions, and how often a one-key slip is fixed with and without the word before.
 * Needs the generated dictionaries and chains (CI makes them) and, for the sentence
 * measurement, MIRABELLE_CONTEXT_SENTENCES=dir with en.test / fr.test (one sentence per line).
 */
class ContextModelTest {

    companion object {
        const val MAX_SENTENCES = 5000
    }

    private val dirs = listOfNotNull(System.getenv("MIRABELLE_DICT_DIR"), "src/main/res/raw", "app/src/main/res/raw")

    private fun file(name: String) = dirs.map { File(it, name) }.firstOrNull { it.exists() }

    private fun load(lang: String): DeterministicPredictor? {
        val words = file("${lang}_words.txt") ?: return null
        val next = file("${lang}_next.txt") ?: return null
        val entries = words.readLines().mapNotNull { line ->
            val parts = line.split('\t')
            parts.getOrNull(1)?.trim()?.toIntOrNull()?.let { WordEntry(parts[0].trim(), it) }
        }
        if (entries.size < 5000) return null
        return DeterministicPredictor().apply {
            loadDictionary(entries)
            val lines = next.readLines()
            val t0 = System.nanoTime()
            nextWords = NextWordModel().apply { load(lines.asSequence()) }.takeIf { !it.isEmpty }
            println("== $lang chain: ${lines.size} contexts loaded in %.0f ms".format((System.nanoTime() - t0) / 1e6))
        }.takeIf { it.nextWords != null }
    }

    private fun touches(typed: String, centers: KeyCenters) =
        typed.map { c -> val p = centers[c.lowercaseChar()]; KeyTouch(p?.first ?: Float.NaN, p?.second ?: Float.NaN, c) }

    /** The other key closest to [c]: the likeliest slip. */
    private fun neighbour(c: Char, centers: KeyCenters): Char? {
        val p = centers[c] ?: return null
        return centers.entries.filter { it.key != c && it.key in 'a'..'z' }
            .minByOrNull { (it.value.first - p.first).let { d -> d * d } + (it.value.second - p.second).let { d -> d * d } }?.key
    }

    private val token = Regex("[a-zà-öø-ÿœæ]+(?:['’][a-zà-öø-ÿœæ]+)*|[.!?]", RegexOption.IGNORE_CASE)

    private fun measure(lang: String, p: DeterministicPredictor, centers: KeyCenters, sentences: List<String>) {
        var nextTotal = 0; var nextHit = 0; var nextTop1 = 0
        var typos = 0; var fixedPlain = 0; var fixedContext = 0; var better = 0; var worse = 0
        var spacePlain = 0; var spaceContext = 0
        var prefixTotal = 0; val prefixPlain = IntArray(3); val prefixContext = IntArray(3)
        for (s in sentences) {
            var prev: List<String>? = listOf(NextWordModel.START)
            for (m in token.findAll(s.replace('’', '\''))) {
                val t = m.value.lowercase()
                if (t in setOf(".", "!", "?")) { prev = listOf(NextWordModel.START); continue }
                if (!p.isWord(t)) { prev = null; continue }
                if (prev != null && t.length >= 4 && t.all { it in 'a'..'z' }) {
                    // Completions: is the word in the 4 chips after typing 1, 2, 3 letters?
                    prefixTotal++
                    for (k in 1..3) {
                        val part = t.substring(0, k)
                        val a = p.suggest(part, touches(part, centers), centers, elision = lang == "fr")
                        val b = p.suggest(part, touches(part, centers), centers, elision = lang == "fr", previous = prev)
                        if (t in a.words.take(4).map { it.lowercase() }) prefixPlain[k - 1]++
                        if (t in b.words.take(4).map { it.lowercase() }) prefixContext[k - 1]++
                    }
                }
                if (prev != null) {
                    nextTotal++
                    val predicted = p.predictNext(prev, 3).map { it.lowercase() }
                    if (t in predicted) nextHit++
                    if (predicted.firstOrNull() == t) nextTop1++
                }
                if (t.length >= 3 && t.all { it in 'a'..'z' }) {
                    val i = t.length / 2
                    neighbour(t[i], centers)?.let { n ->
                        val typo = t.substring(0, i) + n + t.substring(i + 1)
                        if (!p.isWord(typo)) {
                            typos++
                            val a = p.suggest(typo, touches(typo, centers), centers, elision = lang == "fr")
                            val b = p.suggest(typo, touches(typo, centers), centers, elision = lang == "fr", previous = prev)
                            val okA = a.words.firstOrNull()?.lowercase() == t
                            val okB = b.words.firstOrNull()?.lowercase() == t
                            if (okA) fixedPlain++
                            if (okB) fixedContext++
                            if (okB && !okA) better++
                            if (okA && !okB) worse++
                            if (a.spaceWord?.lowercase() == t) spacePlain++
                            if (b.spaceWord?.lowercase() == t) spaceContext++
                        }
                    }
                }
                prev = (prev ?: emptyList()).takeLast(1) + t
            }
        }
        fun pct(a: Int, b: Int) = "%.1f%%".format(100.0 * a / maxOf(1, b))
        println("== $lang next word: top-3 ${pct(nextHit, nextTotal)}, top-1 ${pct(nextTop1, nextTotal)} of $nextTotal")
        println(
            "== $lang slips: first chip right ${pct(fixedPlain, typos)} -> ${pct(fixedContext, typos)} with context " +
                "(+$better / -$worse); Space fixes ${pct(spacePlain, typos)} -> ${pct(spaceContext, typos)} of $typos"
        )
        println(
            "== $lang completions (word in 4 chips after 1/2/3 letters): " +
                (0..2).joinToString(", ") { "${pct(prefixPlain[it], prefixTotal)} -> ${pct(prefixContext[it], prefixTotal)}" } +
                " of $prefixTotal"
        )
        assertTrue("$lang: context made slips worse", fixedContext >= fixedPlain)
    }

    @Test
    fun heldOutSentences() {
        // Spec: N-3, N-5
        val dir = System.getenv("MIRABELLE_CONTEXT_SENTENCES")
        assumeTrue("no held-out sentences", dir != null)
        for ((lang, centers) in listOf("en" to KeyGeometry.centers(KeyLayouts.QWERTY), "fr" to KeyGeometry.centers(KeyLayouts.AZERTY))) {
            val p = load(lang) ?: continue
            val f = File(dir!!, "$lang.test").takeIf { it.exists() } ?: continue
            measure(lang, p, centers, f.readLines().take(MAX_SENTENCES))
        }
    }

    @Test
    fun contextIsTheCurrentSentenceOrLine() {
        // Spec: N-1
        val start = NextWordModel.START
        assertEquals(listOf(start), NextWordModel.contextOf("", complete = true))
        assertEquals(listOf(start), NextWordModel.contextOf("Bonjour. ", complete = true))
        assertEquals(listOf(start), NextWordModel.contextOf("first line\n", complete = true))
        assertEquals(listOf(start, "Je"), NextWordModel.contextOf("Bonjour. Je ", complete = true))
        assertEquals(listOf(start, "Salut"), NextWordModel.contextOf("Salut, ", complete = true))
        assertEquals(listOf("Hier", "j'ai"), NextWordModel.contextOf("Hier j'ai ", complete = true))
        assertEquals(listOf("seven", "eight"), NextWordModel.contextOf("six seven  eight ", complete = true))
        assertEquals(listOf("eight"), NextWordModel.contextOf("one two seven eight ", complete = false)!!.takeLast(1))
        assertEquals(listOf("deux"), NextWordModel.contextOf("un (deux ", complete = false))
        assertNull(NextWordModel.contextOf("à 12 ", complete = true))
        assertNull(NextWordModel.contextOf("   ", complete = false)) // cut text: unknown
    }

    @Test
    fun pickingOnlyNextWordsNeverLoops() {
        // Spec: N-2
        val model = NextWordModel().apply {
            load(
                sequenceOf(
                    "de\t10\tla 5 temps 3",
                    "la\t10\tvie 5 ville 3",
                    "vie\t10\tet 5 est 2",
                    "et\t10\tde 5 la 2",
                    "est\t10\tun 5",
                    "un\t10\tpeu 5",
                    "peu\t10\tde 5"
                )
            )
        }
        val p = DeterministicPredictor().apply {
            loadDictionary(
                listOf("de", "la", "vie", "et", "temps", "ville", "est", "un", "peu").mapIndexed { i, w -> WordEntry(w, 7000 - i) }
            )
            nextWords = model
        }
        val text = StringBuilder("de ")
        repeat(40) {
            val before = text.toString()
            val context = NextWordModel.contextOf(before, complete = true) ?: return@repeat
            val pick = p.predictNext(context, 3, NextWordModel.recentWords(before)).firstOrNull() ?: return@repeat
            text.append(pick).append(' ')
        }
        val words = text.trim().split(' ')
        val pairs = words.zipWithNext()
        assertEquals("a pair came back: $words", pairs.size, pairs.toSet().size)
        // Without the recent text, the chain goes round "de la vie et de la vie ...".
        assertEquals(listOf("la"), p.predictNext(listOf("de"), 1))
        assertEquals(listOf("temps"), p.predictNext(listOf("de"), 1, listOf("de", "la", "vie", "et", "de")))
        assertEquals(listOf("de", "la", "vie"), NextWordModel.recentWords("Et de la vie", 3))
    }

    @Test
    fun chainPredictsAndBreaksTies() {
        // Spec: N-2, N-3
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
    @Test
    fun contextLookupIsFast() {
        // Spec: W-8
        val p = load("fr")
        assumeTrue("no French chain", p != null)
        val centers = KeyGeometry.centers(KeyLayouts.AZERTY)
        val words = listOf("je" to "suis", "il" to "fait", "la" to "maison", "de" to "temps", "<s>" to "bonjour")
            .map { (prev, w) -> listOf(prev) to w }
        val start = System.nanoTime()
        var count = 0
        repeat(50) {
            for ((prev, w) in words) {
                for (k in 1..w.length) {
                    val part = w.substring(0, k)
                    p!!.suggest(part, touches(part, centers), centers, elision = true, previous = prev)
                    p.predictNext(prev, 3)
                    count++
                }
            }
        }
        val avgMs = (System.nanoTime() - start) / 1e6 / count
        println("average suggest() with context + predictNext(): %.3f ms over %d calls".format(avgMs, count))
        assertTrue(avgMs < 2.0)
    }
}
