package com.mirabelle.keyboard.engine

import java.util.Arrays
import java.util.Locale

/**
 * Second-order Markov chain over words, read from `{en,fr}_next.txt` (built offline by
 * `scripts/generate_bigrams.py`). For each word and each pair of words ([START] = start of a
 * sentence or line), it knows the words that most often follow and how often.
 *
 * Static and deterministic: nothing is learnt on the phone. The chain never looks past the
 * current sentence or line; the caller passes [START] there.
 *
 * Packed for memory (about 150k contexts, a few MB): words are numbered once; each context is a sorted
 * Long key (word ids) pointing into one IntArray of (follower id << 12 | probability × 4095).
 */
class NextWordModel(series: List<List<String>> = emptyList()) {
    /** The series it continues (N-4); empty turns them off. */
    @Volatile
    var series: List<List<String>> = series

    private class Data(
        val ids: HashMap<String, Int>,
        val vocab: ArrayList<String>,
        val keys: LongArray,
        val starts: IntArray,
        val packed: IntArray
    )

    @Volatile
    private var data = Data(HashMap(), ArrayList(), LongArray(0), IntArray(0), IntArray(0))

    val isEmpty: Boolean get() = data.keys.isEmpty()

    private fun key(first: Int, second: Int): Long = (first.toLong() shl 32) or second.toLong()

    /** Lines: `prev<TAB>total<TAB>next1 count1 next2 count2 ...`, most frequent first; prev is one word or two. */
    fun load(lines: Sequence<String>) {
        val ids = HashMap<String, Int>()
        val vocab = ArrayList<String>()
        fun idOf(word: String): Int = ids.getOrPut(word) { vocab.add(word); vocab.size }
        var rawKeys = LongArray(1 shl 14)
        var rawStarts = IntArray(1 shl 14)
        var out = IntArray(1 shl 16)
        var count = 0
        var used = 0
        for (line in lines) {
            val tab1 = line.indexOf('\t')
            val tab2 = line.indexOf('\t', tab1 + 1)
            if (tab1 <= 0 || tab2 < 0) continue
            val total = line.substring(tab1 + 1, tab2).trim().toIntOrNull()?.takeIf { it > 0 } ?: continue
            val prev = line.substring(0, tab1)
            val space = prev.indexOf(' ')
            val k = if (space < 0) key(0, idOf(prev)) else key(idOf(prev.substring(0, space)), idOf(prev.substring(space + 1)))
            val pairs = line.substring(tab2 + 1).trim().split(' ')
            val n = pairs.size / 2
            if (n == 0) continue
            if (count == rawKeys.size) {
                rawKeys = rawKeys.copyOf(count * 2); rawStarts = rawStarts.copyOf(count * 2)
            }
            if (used + n > out.size) out = out.copyOf(maxOf(out.size * 2, used + n))
            rawKeys[count] = k
            rawStarts[count] = used
            for (i in 0 until n) {
                val c = pairs[2 * i + 1].toIntOrNull() ?: 0
                val q = ((c.toDouble() / total) * QUANT).toInt().coerceIn(1, QUANT)
                out[used++] = (idOf(pairs[2 * i]) shl 12) or q
            }
            count++
        }
        // Sort contexts by key; each keeps its own slice of [out], ending where the next one starts.
        val ends = IntArray(count) { if (it + 1 < count) rawStarts[it + 1] else used }
        val order = (0 until count).sortedBy { rawKeys[it] }
        val sortedKeys = LongArray(count) { rawKeys[order[it]] }
        val sortedStarts = IntArray(count + 1)
        val sorted = IntArray(used)
        var pos = 0
        for ((i, o) in order.withIndex()) {
            sortedStarts[i] = pos
            for (j in rawStarts[o] until ends[o]) sorted[pos++] = out[j]
        }
        sortedStarts[count] = pos
        data = Data(ids, vocab, sortedKeys, sortedStarts, sorted)
    }

    /** Index of the context with key [k] in [d], or -1. */
    private fun find(d: Data, k: Long): Int = Arrays.binarySearch(d.keys, k).let { if (it >= 0) it else -1 }

    private fun known(d: Data, word: String): Boolean = d.ids[word]?.let { find(d, key(0, it)) >= 0 } ?: false

    /**
     * The table key for a word just typed: lower case, typographic apostrophe made plain; an
     * elided or hyphenated word the table does not know falls back to the part after "'" or "-".
     */
    fun contextKey(word: String?): String? = contextKey(data, word)

    private fun contextKey(d: Data, word: String?): String? {
        if (word == null) return null
        if (word == START) return START
        val w = word.lowercase(Locale.ROOT).replace('’', '\'')
        if (known(d, w)) return w
        val apostrophe = w.indexOf('\'')
        if (apostrophe in 1 until w.lastIndex) {
            val rest = w.substring(apostrophe + 1)
            if (known(d, rest)) return rest
        }
        val hyphen = w.lastIndexOf('-')
        if (hyphen in 1 until w.lastIndex) {
            val rest = w.substring(hyphen + 1)
            if (known(d, rest)) return rest
        }
        return w
    }

    /** Context indexes for [context] (oldest first): the last two words, and the last one; -1 when unseen. */
    private fun contexts(d: Data, context: List<String>?): Pair<Int, Int> {
        if (context.isNullOrEmpty()) return -1 to -1
        val last = contextKey(d, context.last())?.let { d.ids[it] } ?: return -1 to -1
        val one = find(d, key(0, last))
        val two = if (context.size >= 2) {
            contextKey(d, context[context.size - 2])?.let { d.ids[it] }?.let { find(d, key(it, last)) } ?: -1
        } else {
            -1
        }
        return two to one
    }

    private inline fun forEachFollower(d: Data, index: Int, action: (String, Double) -> Unit) {
        if (index < 0) return
        for (j in d.starts[index] until d.starts[index + 1]) {
            val v = d.packed[j]
            action(d.vocab[(v ushr 12) - 1], (v and 0xFFF).toDouble() / QUANT)
        }
    }

    /**
     * Most likely next words after [context] (the words before, oldest first; [START] at the
     * start of a sentence or line), most likely first: what follows the last two words, then
     * what follows the last one.
     */
    fun next(context: List<String>?, limit: Int): List<String> {
        val d = data
        val (two, one) = contexts(d, context)
        val out = LinkedHashSet<String>()
        Sequences.next(context, series)?.let { out.add(it) }
        forEachFollower(d, two) { w, _ -> out.add(w) }
        forEachFollower(d, one) { w, _ -> out.add(w) }
        return out.take(limit)
    }

    /**
     * Followers of [context] with P(word | context): the two-word estimate mixed with the
     * one-word one ([PAIR_WEIGHT]) when the pair was seen, otherwise the one-word estimate.
     */
    fun followers(context: List<String>?): Map<String, Double> {
        val d = data
        val (two, one) = contexts(d, context)
        val sequel = Sequences.next(context, series)
        if (two < 0 && one < 0 && sequel == null) return emptyMap()
        val out = HashMap<String, Double>()
        val oneWeight = if (two >= 0) 1 - PAIR_WEIGHT else 1.0
        forEachFollower(d, one) { w, p -> out[w] = oneWeight * p }
        forEachFollower(d, two) { w, p -> out[w] = (out[w] ?: 0.0) + PAIR_WEIGHT * p }
        // A series in progress ("five six" -> seven) is near certain.
        if (sequel != null) out[sequel] = SERIES_PROBABILITY
        return out
    }

    /** The next item of a series in progress ("five six" -> seven), if any. */
    fun sequel(context: List<String>?): String? = Sequences.next(context, series)

    /** P(word | context) as counted (see [followers]), 0 when not among the kept followers. */
    fun probability(context: List<String>?, word: String): Double = followers(context)[word.lowercase(Locale.ROOT)] ?: 0.0

    companion object {
        const val START = "<s>"

        /** Share of the two-word estimate when the last two words were seen together. */
        const val PAIR_WEIGHT = 0.7
        private const val QUANT = 4095
        private const val SERIES_PROBABILITY = 0.9

        private val WORD = Regex("[\\p{L}]+(?:['’-][\\p{L}]+)*['’]?")
        private const val SENTENCE_END = ".!?…\n"

        /**
         * The context for the next word from the text before the cursor: the last two words of
         * the current sentence or line, oldest first, with [START] in front when the sentence or
         * line starts there; just [START] when it has no word yet; null when the text just
         * before is not a word (a number, a symbol). [complete]: [textBefore] reaches the start
         * of the field (it was not cut).
         */
        fun contextOf(textBefore: String, complete: Boolean): List<String>? {
            val cut = textBefore.indexOfLast { it in SENTENCE_END }
            val segment = textBefore.substring(cut + 1)
            val found = WORD.findAll(segment).toList()
            if (found.isEmpty()) {
                if (cut < 0 && !complete) return null
                return if (segment.all { it.isWhitespace() || it in OPENERS }) listOf(START) else null
            }
            val last = found.last()
            val after = segment.substring(last.range.last + 1)
            if (!after.all { it.isWhitespace() || it == ',' }) return null
            if (found.size == 1) {
                val head = segment.substring(0, last.range.first)
                val starts = (cut >= 0 || complete) && head.all { it.isWhitespace() || it in OPENERS }
                return if (starts) listOf(START, last.value) else listOf(last.value)
            }
            val prev = found[found.size - 2]
            // Only words next to each other (a space or a comma between) form a pair.
            val between = segment.substring(prev.range.last + 1, last.range.first)
            return if (between.all { it.isWhitespace() || it == ',' }) listOf(prev.value, last.value) else listOf(last.value)
        }

        private const val OPENERS = "\"'«»“”(-–—"
    }
}
