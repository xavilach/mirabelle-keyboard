package com.mirabelle.keyboard.engine

import java.io.File
import org.junit.Assert.assertTrue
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

    private fun load(lang: String): DeterministicPredictor? {
        val entries = FullData.words(lang) ?: return null
        val next = FullData.file("${lang}_next.txt") ?: return null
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
        FullData.assume("held-out sentences (MIRABELLE_CONTEXT_SENTENCES)", dir != null)
        for ((lang, centers) in listOf("en" to KeyGeometry.centers(KeyLayouts.QWERTY), "fr" to KeyGeometry.centers(KeyLayouts.AZERTY))) {
            val p = load(lang)
            FullData.assume("$lang dictionary and chain", p != null)
            val f = File(dir!!, "$lang.test").takeIf { it.exists() }
            FullData.assume("$lang held-out sentences", f != null)
            measure(lang, p!!, centers, f!!.readLines().take(MAX_SENTENCES))
        }
    }

    @Test
    fun contextLookupIsFast() {
        // Spec: W-8
        val p = load("fr")
        FullData.assume("French chain", p != null)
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
