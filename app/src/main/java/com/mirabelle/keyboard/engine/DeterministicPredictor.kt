package com.mirabelle.keyboard.engine

import java.text.Normalizer
import kotlin.math.hypot
import kotlin.math.min

data class WordEntry(val word: String, val frequency: Int)

/** A tap: where it landed in key units (NaN when unknown) and the letter it typed. */
data class KeyTouch(val x: Float, val y: Float, val primaryChar: Char)

/** Key centres in key units: x in key widths, y in rows. */
typealias KeyCenters = Map<Char, Pair<Float, Float>>

enum class Kind { CORRECTION, COMPLETION, SPLIT }

/** One suggestion. [cost] is in edits, [score] ranks (lower is better). */
data class Candidate(val word: String, val kind: Kind, val cost: Double, val score: Double)

/**
 * What the strip should offer for the word being typed. [spaceIndex] is the candidate that
 * Space (or a word-ending mark) applies, or -1 when Space keeps what was typed.
 */
data class Suggestions(val candidates: List<Candidate>, val spaceIndex: Int, val typedIsWord: Boolean) {
    val words: List<String> get() = candidates.map { it.word }
    val spaceWord: String? get() = candidates.getOrNull(spaceIndex)?.word

    companion object {
        val EMPTY = Suggestions(emptyList(), -1, false)
    }
}

/** Lowercase, accents and apostrophes/hyphens removed, œ/æ spelled out: "Aujourd'hui" -> "aujourdhui". */
fun String.lettersKey(): String {
    val lower = lowercase().replace("œ", "oe").replace("æ", "ae")
    return Normalizer.normalize(lower, Normalizer.Form.NFD).filter { it in 'a'..'z' }
}

/**
 * Deterministic word engine for one language: the same taps on the same text always give the
 * same suggestions. The only words it gets on the phone are the personal ones ([setPersonal]).
 *
 * Words are stored in a trie keyed by their bare letters ([lettersKey]), so "ecole" reaches
 * "école" and "jai" reaches "j'ai" for free. Typing is matched against the trie with a
 * weighted Damerau-Levenshtein distance whose letter costs come from where each tap landed
 * (see [TuningConfig]): a neighbouring key is cheap, a far key is expensive, a doubled or
 * swapped letter is cheap. The search walks the trie once, row by row, and stops a branch as
 * soon as it can no longer stay under the budget.
 */
class DeterministicPredictor {

    /** Trie node: children in small parallel arrays, the 5 most frequent words below it, the words ending here. */
    private class Node {
        private var keys = CharArray(0)
        private var kids = arrayOfNulls<Node>(0)
        val top = ArrayList<WordEntry>(1)
        var exact: ArrayList<WordEntry>? = null

        fun child(c: Char): Node? {
            for (i in keys.indices) if (keys[i] == c) return kids[i]
            return null
        }

        inline fun forEachChild(action: (Char, Node) -> Unit) {
            for (i in keys.indices) action(keys[i], kids[i]!!)
        }

        fun childOrCreate(c: Char): Node {
            child(c)?.let { return it }
            val node = Node()
            keys = keys.copyOf(keys.size + 1).also { it[it.lastIndex] = c }
            kids = kids.copyOf(kids.size + 1).also { it[it.lastIndex] = node }
            return node
        }

        fun offerTop(entry: WordEntry) {
            if (top.any { it.word == entry.word }) return
            if (top.size < 5) {
                top.add(entry)
            } else if (entry.frequency > top.last().frequency) {
                top[top.lastIndex] = entry
            } else {
                return
            }
            top.sortByDescending { it.frequency }
        }

        fun addExact(entry: WordEntry) {
            val list = exact ?: ArrayList<WordEntry>(1).also { exact = it }
            if (list.none { it.word == entry.word }) {
                list.add(entry)
                list.sortByDescending { it.frequency }
            }
        }
    }

    /** The trie, the frequencies and the swipe index, built together and swapped as one. */
    private class Index(
        val root: Node,
        /** Each word (lowercase, accents and apostrophes kept) and its frequency. */
        val frequencies: HashMap<String, Int>,
        /** Words by (first letter, last letter) of their bare letters. */
        val swipeIndex: HashMap<Int, MutableList<WordEntry>>,
        /** The personal words this index holds (lowercase), W-17. */
        val personal: Set<String>
    )

    @Volatile
    private var index = Index(Node(), HashMap(), HashMap(), emptySet())
    private val root: Node get() = index.root
    private val frequencies: Map<String, Int> get() = index.frequencies
    private val swipeIndex: Map<Int, MutableList<WordEntry>> get() = index.swipeIndex

    /** The dictionary as loaded, without the personal words. */
    private var base: List<WordEntry> = emptyList()

    /** The personal words, as given to [setPersonal]. */
    private var personalWords: List<String> = emptyList()

    /** Next-word chain for this language, if loaded: used by [suggest] and [predictNext]. */
    var nextWords: NextWordModel? = null

    /**
     * Whether a token is a word of the other language. Space never corrects such a
     * word: it is a safety check only, the other language is never offered as a suggestion.
     */
    var isForeignWord: ((String) -> Boolean)? = null

    /** How clear a correction must be for Space to apply it (W-13): the Correction setting. */
    @Volatile
    var spaceRule: SpaceRule = SpaceRule.NORMAL

    /**
     * Likely next words after [previous] (oldest first; [NextWordModel.START] at the start of a
     * sentence or line), most likely first, in the dictionary's own spelling.
     */
    fun predictNext(previous: List<String>?, limit: Int): List<String> {
        val model = nextWords ?: return emptyList()
        return model.next(previous, limit * 2)
            .mapNotNull { w -> node(w.lettersKey())?.exact?.firstOrNull { it.word.equals(w, ignoreCase = true) }?.word }
            .take(limit)
    }

    fun loadDictionary(entries: List<WordEntry>) {
        base = entries
        index = build()
    }

    /**
     * The personal dictionary (W-17): each of [words] becomes a word at
     * [TuningConfig.PERSONAL_FREQ], unless the dictionary already has it. Replaces the words
     * given before. The search keeps using the old words until the new ones are ready.
     */
    fun setPersonal(words: Collection<String>) {
        val list = words.toList()
        if (list == personalWords) return
        personalWords = list
        index = build()
    }

    /** True if [word] is in the dictionary only because it is a personal word. */
    fun isPersonal(word: String): Boolean = word.lowercase().replace('’', '\'') in index.personal

    private fun build(): Index {
        val newRoot = Node()
        val freqs = HashMap<String, Int>()
        val swipes = HashMap<Int, MutableList<WordEntry>>()
        fun add(entry: WordEntry) {
            val key = entry.word.lettersKey()
            if (key.isEmpty()) return
            freqs.merge(entry.word.lowercase(), entry.frequency, ::maxOf)
            var node = newRoot
            for (c in key) {
                node = node.childOrCreate(c)
                node.offerTop(entry)
            }
            node.addExact(entry)
            if (key.length >= 2) swipes.getOrPut(swipeKey(key.first(), key.last())) { ArrayList(4) }.add(entry)
        }
        for (entry in base) add(entry)
        val personal = HashSet<String>()
        for (word in personalWords) {
            val lower = word.lowercase()
            if (lower in freqs) continue
            add(WordEntry(word, TuningConfig.PERSONAL_FREQ))
            personal.add(lower)
        }
        return Index(newRoot, freqs, swipes, personal)
    }

    /** True if [word] is in the dictionary exactly as typed (case-insensitive, accents count). */
    fun isWord(word: String): Boolean = word.lowercase().replace('’', '\'') in frequencies

    /** [word]'s frequency (Zipf × 1000), or 0 when it is not a word. */
    fun frequency(word: String): Int = frequencies[word.lowercase().replace('’', '\'')] ?: 0

    /** Like [frequency]; with [elision], an elision counts as its stem: "l'école" as "école". */
    fun frequencyWithElision(token: String, elision: Boolean): Int {
        val whole = frequency(token)
        if (whole > 0) return whole
        val i = elisionIndex(token, elision)
        return if (i > 0) frequency(token.substring(i)) else 0
    }

    /**
     * The frequency of the most frequent word spelled with [token]'s letters, accents and
     * apostrophes aside: "tres" gives "très"'s, "jai" "j'ai"'s; 0 when there is none.
     */
    fun bareFrequency(token: String): Int = bestExact(token.lettersKey())?.frequency ?: 0

    /** [token] is a word, or (French) an elision whose stem is a word: "l'école". */
    fun isWordWithElision(token: String, elision: Boolean): Boolean {
        if (isWord(token)) return true
        val i = elisionIndex(token, elision)
        return i > 0 && isWord(token.substring(i))
    }

    private fun node(key: String): Node? {
        var node = root
        for (c in key) node = node.child(c) ?: return null
        return node
    }

    /** Most frequent word whose bare letters are exactly [key]. */
    private fun bestExact(key: String): WordEntry? = node(key)?.exact?.firstOrNull()

    /**
     * The [n] letters most likely to come next after [prefix] (accents ignored), ranked by the
     * most frequent word each one leads to. Empty if no word starts with [prefix].
     */
    fun nextLetters(prefix: String, n: Int = 3): List<Char> {
        val node = node(prefix.lettersKey()) ?: return emptyList()
        val ranked = ArrayList<Pair<Char, Int>>()
        node.forEachChild { c, child -> ranked.add(c to (child.top.firstOrNull()?.frequency ?: 0)) }
        return ranked.sortedByDescending { it.second }.take(n).map { it.first }
    }

    /**
     * How likely each letter is to come next after [prefix] (accents ignored), from the
     * frequencies of the most common words below it. The rest of the probability is "the word
     * is finished", so the values add up to at most 1. Empty if no word starts with [prefix].
     */
    fun nextLetterProbabilities(prefix: String): Map<Char, Double> {
        val node = node(prefix.lettersKey()) ?: return emptyMap()
        fun mass(entries: List<WordEntry>) = entries.sumOf { Math.pow(10.0, it.frequency / 1000.0) }
        val byLetter = HashMap<Char, Double>()
        node.forEachChild { c, child -> byLetter[c] = mass(child.top) }
        val total = byLetter.values.sum() + mass(node.exact ?: emptyList())
        if (total <= 0.0) return emptyMap()
        return byLetter.mapValues { it.value / total }
    }

    // --- Suggestions for the word being typed ---

    /**
     * Suggestions for [typed], tapped as [touches] (one per typed character, key units; may be
     * shorter or NaN for words that were not typed just now) on a keyboard with [keyCenters].
     * [elision]: French, so "l'", "qu'", "j'" … are kept in front and only the rest is searched.
     * [previous]: the words before in the same sentence or line, oldest first (from
     * [NextWordModel.contextOf]; null when unknown); with [nextWords] loaded it favours words
     * that often follow them.
     */
    fun suggest(
        typed: String,
        touches: List<KeyTouch>,
        keyCenters: KeyCenters,
        elision: Boolean,
        limit: Int = 8,
        previous: List<String>? = null
    ): Suggestions {
        if (typed.isEmpty()) return Suggestions.EMPTY
        val cut = elisionIndex(typed, elision)
        val prefix = typed.substring(0, cut)
        val stem = typed.substring(cut)
        val typedIsWord = isWord(typed) || (cut > 0 && isWord(stem))
        if (stem.isEmpty()) return Suggestions(emptyList(), -1, typedIsWord)
        val stemTouches = if (touches.size == typed.length) touches.drop(cut) else emptyList()

        // After an elision the context is the elision itself ("l'" + école).
        val model = nextWords
        val context = when {
            model == null -> emptyMap()
            cut > 0 -> model.followers((previous ?: emptyList()) + prefix.lowercase().replace('’', '\''))
            else -> model.followers(previous)
        }
        val sequel = if (cut > 0) null else model?.sequel(previous)
        val ranked = rank(stem, stemTouches, keyCenters, typedIsWord, context, sequel)
            .filter { !it.word.equals(stem, ignoreCase = true) }
            .map { if (prefix.isEmpty()) it else it.copy(word = prefix + it.word) }
            .take(limit)

        val foreign = stem.lettersKey().length >= TuningConfig.FOREIGN_MIN_LETTERS &&
            isForeignWord?.let { it(typed) || (cut > 0 && it(stem)) } == true
        // "i" -> "I", "i'm" -> "I'm": a word the dictionary only has capitalised, typed in lower case.
        val capital = if (cut == 0) capitalForm(typed) else null
        if (capital != null) {
            val fix = Candidate(capital, Kind.CORRECTION, 0.0, (ranked.firstOrNull()?.score ?: 0.0) - 1.0)
            return Suggestions((listOf(fix) + ranked.filter { it.word != capital }).take(limit), 0, typedIsWord)
        }
        val space = if (typedIsWord) -1 else spaceChoice(ranked, typed, foreign)
        return Suggestions(ranked, space, typedIsWord)
    }

    /** The dictionary's capitalised spelling of [typed] when it has no lower-case one ("i" -> "I"). */
    private fun capitalForm(typed: String): String? {
        if (typed.any { it.isUpperCase() }) return null
        val forms = node(typed.lettersKey())?.exact?.filter { it.word.equals(typed.replace('’', '\''), ignoreCase = true) } ?: return null
        if (forms.isEmpty() || forms.any { e -> e.word.none { it.isUpperCase() } }) return null
        return forms.first().word
    }

    private fun accented(word: String) = word.count { it.isLetter() && it.lowercaseChar() !in 'a'..'z' }

    /** Index of the correction Space may apply: clearly best, close in length, within budget. */
    /** [stem] is the whole token as typed, elision included, like the ranked words. */
    private fun spaceChoice(ranked: List<Candidate>, stem: String, foreign: Boolean): Int {
        val typedKey = stem.lettersKey()
        val typedLetters = typedKey.length
        val corrections = ranked.withIndex().filter { it.value.kind == Kind.CORRECTION }
        val best = corrections.firstOrNull() ?: return -1
        val bestKey = best.value.word.lettersKey()
        // A word of the other language may only gain an apostrophe or accents ("dont" -> "don't").
        if (foreign && bestKey != typedKey) return -1
        // Never drop the first letter typed ("gboard" -> "board"): it was meant.
        if (typedKey.length == bestKey.length + 1 && typedKey.substring(1) == bestKey) return -1
        // Never take away an apostrophe the user typed ("J'ai" -> "Jai").
        if (stem.any { it == '\'' || it == '’' } && best.value.word.none { it == '\'' || it == '’' }) return -1
        // Never take away an accent the user typed ("Â" -> "A"): it was picked. Changing it is
        // a slip like any other ("aprés" -> "après").
        if (accented(best.value.word) < accented(stem)) return -1
        // The best correction must also be the best suggestion overall (a much likelier
        // completion means the word is probably not finished).
        if (ranked.first() !== best.value && ranked.first().score + TuningConfig.SPACE_MARGIN < best.value.score) return -1
        val letters = bestKey.length
        if (kotlin.math.abs(letters - typedLetters) > TuningConfig.SPACE_MAX_LENGTH_DIFF) return -1
        val second = corrections.getOrNull(1)?.value
        if (second != null && second.score - best.value.score < spaceRule.margin) return -1
        // The taps must not point clearly at another word: frequency alone may not win Space.
        val closest = corrections.minOf { it.value.cost }
        if (best.value.cost - closest > spaceRule.slack) return -1
        return best.index
    }

    /**
     * Score bonus (in Zipf units, like frequency/1000) for a word that often follows the word
     * before: log10(1 + P(w|prev) / P(w)), capped. 0 for a pair never counted, so without
     * context the ranking is unchanged.
     */
    private fun contextBonus(entry: WordEntry, kind: Kind, context: Map<String, Double>): Double {
        if (context.isEmpty()) return 0.0
        val p = context[entry.word.lowercase()] ?: return 0.0
        val unigram = Math.pow(10.0, entry.frequency / 1000.0 - 9.0)
        // A completion only fills a chip; a correction may also be applied by Space, so its cap is lower.
        val cap = if (kind == Kind.COMPLETION) TuningConfig.CONTEXT_MAX_BONUS_COMPLETION else TuningConfig.CONTEXT_MAX_BONUS
        return min(cap, TuningConfig.CONTEXT_WEIGHT * kotlin.math.log10(1.0 + p / unigram))
    }

    private fun rank(
        stem: String,
        touches: List<KeyTouch>,
        centers: KeyCenters,
        typedIsWord: Boolean,
        context: Map<String, Double> = emptyMap(),
        sequel: String? = null
    ): List<Candidate> {
        // Letters typed (bare), each with the point it was typed at.
        val letters = StringBuilder()
        val points = ArrayList<Pair<Float, Float>?>()
        for ((i, ch) in stem.withIndex()) {
            val key = ch.toString().lettersKey()
            if (key.isEmpty()) continue
            val touch = touches.getOrNull(i)?.takeIf { it.x.isFinite() && it.y.isFinite() }
            for (k in key) {
                letters.append(k)
                points.add(if (touch != null) touch.x to touch.y else centers[k])
            }
        }
        if (letters.isEmpty()) return emptyList()
        val t = letters.toString()
        val n = t.length
        val capsMode = caseOf(stem)

        val best = HashMap<String, Candidate>()
        fun offer(entry: WordEntry, kind: Kind, cost: Double, extraLetters: Int) {
            val c = cost + accentPenalty(stem, entry.word)
            val weighted = when (kind) {
                Kind.COMPLETION -> c + TuningConfig.COMPLETION_PENALTY + TuningConfig.COMPLETION_LETTER_PENALTY * extraLetters
                Kind.SPLIT -> c
                Kind.CORRECTION -> c
            }
            val score = TuningConfig.COST_WEIGHT * weighted - entry.frequency / 1000.0 -
                if (kind == Kind.COMPLETION && sequel != null && entry.word.equals(sequel, ignoreCase = true)) {
                    TuningConfig.SERIES_BONUS // "five six s" -> seven: a series in progress wins
                } else {
                    contextBonus(entry, kind, context)
                }
            val word = formatCase(entry.word, capsMode)
            val prev = best[word]
            if (prev == null) {
                best[word] = Candidate(word, kind, c, score)
                return
            }
            // Reached twice (say as a completion and as a correction): keep the better score,
            // and it counts as a correction, with its correction cost, if it is one either way.
            val isCorrection = prev.kind == Kind.CORRECTION || kind == Kind.CORRECTION
            val cost = when {
                prev.kind == Kind.CORRECTION && kind == Kind.CORRECTION -> min(prev.cost, c)
                prev.kind == Kind.CORRECTION -> prev.cost
                kind == Kind.CORRECTION -> c
                else -> min(prev.cost, c)
            }
            best[word] = Candidate(word, if (isCorrection) Kind.CORRECTION else prev.kind, cost, min(prev.score, score))
        }

        search(t, points, centers) { entry, kind, cost, extra -> offer(entry, kind, cost, extra) }
        // Words that often follow the words before and start with what was typed are offered
        // too, even when the trie keeps only more frequent words there ("eight n" -> nine).
        for (w in context.keys) {
            val key = w.lettersKey()
            if (key.length <= n || !key.startsWith(t)) continue
            val entry = node(key)?.exact?.firstOrNull { it.word.equals(w, ignoreCase = true) } ?: continue
            offer(entry, Kind.COMPLETION, 0.0, key.length - n)
        }
        // A split is offered for a non-word, or for a rare "word" made of two very common ones
        // ("ofthe" is in wordfreq's list).
        val typedFreq = node(t)?.exact?.firstOrNull { it.word.equals(stem, ignoreCase = true) }?.frequency ?: 0
        val split = bestSplit(t, centers)?.takeIf { (l, r, _) ->
            !typedIsWord || (typedFreq < TuningConfig.RARE_WORD && min(l.frequency, r.frequency) >= TuningConfig.COMMON_WORD)
        }
        split?.let { (l, r, cost) ->
            val word = formatCase(l.word, capsMode) + " " + formatCase(r.word, if (capsMode == Caps.ALL) Caps.ALL else Caps.NONE)
            val score = TuningConfig.COST_WEIGHT * cost - min(l.frequency, r.frequency) / 1000.0
            best[word] = Candidate(word, Kind.SPLIT, cost, score)
        }
        return best.values.sortedWith(compareBy<Candidate> { it.score }.thenBy { it.word })
    }

    /** Walks the trie with one row of the edit-distance table per letter, within budget. */
    private fun search(
        t: String,
        points: List<Pair<Float, Float>?>,
        centers: KeyCenters,
        emit: (WordEntry, Kind, Double, Int) -> Unit
    ) {
        val n = t.length
        val budget = TuningConfig.budget(n)
        // Substitution cost of each typed position for each letter a..z.
        val sub = Array(n) { j ->
            DoubleArray(26) { k ->
                val c = 'a' + k
                if (c == t[j]) {
                    0.0
                } else {
                    val p = points[j]
                    val q = centers[c]
                    if (p == null || q == null) {
                        TuningConfig.SUB_FAR
                    } else {
                        val d = hypot(p.first - q.first, p.second - q.second).toDouble()
                        if (d <= 1.0) {
                            TuningConfig.SUB_NEAR * d
                        } else {
                            min(TuningConfig.SUB_FAR, TuningConfig.SUB_NEAR + TuningConfig.SUB_SLOPE * (d - 1.0))
                        }
                    }
                }
            }
        }
        fun near(a: Char, b: Char): Boolean {
            val p = centers[a] ?: return false
            val q = centers[b] ?: return false
            return hypot(p.first - q.first, p.second - q.second) <= TuningConfig.SLIP_RADIUS
        }
        val ins = DoubleArray(n) { j ->
            when {
                j > 0 && t[j] == t[j - 1] -> TuningConfig.INSERT_DOUBLE
                (j > 0 && near(t[j], t[j - 1])) || (j + 1 < n && near(t[j], t[j + 1])) -> TuningConfig.INSERT_SLIP
                else -> TuningConfig.INSERT
            }
        }
        val first = DoubleArray(n + 1)
        for (j in 1..n) first[j] = first[j - 1] + ins[j - 1]
        val word = CharArray(n + 8 + 4)
        val completionDepths = maxOf(1, n - 1)..(n + 1)

        fun visit(node: Node, depth: Int, prev: DoubleArray, prevPrev: DoubleArray?) {
            if (depth >= word.size) return
            node.forEachChild { c, kid ->
                val del = if (depth > 0 && word[depth - 1] == c) TuningConfig.DELETE_DOUBLE else TuningConfig.DELETE
                val ci = c - 'a'
                val row = DoubleArray(n + 1)
                row[0] = prev[0] + del
                var rowMin = row[0]
                for (j in 1..n) {
                    var v = prev[j - 1] + sub[j - 1][ci]
                    val a = row[j - 1] + ins[j - 1]
                    if (a < v) v = a
                    val b = prev[j] + del
                    if (b < v) v = b
                    if (prevPrev != null && j >= 2 && t[j - 1] == word[depth - 1] && t[j - 2] == c && t[j - 1] != t[j - 2]) {
                        val s = prevPrev[j - 2] + TuningConfig.TRANSPOSE
                        if (s < v) v = s
                    }
                    row[j] = v
                    if (v < rowMin) rowMin = v
                }
                word[depth] = c
                val d = depth + 1
                val exact = kid.exact
                if (exact != null && row[n] <= budget) for (e in exact) emit(e, Kind.CORRECTION, row[n], 0)
                if (d in completionDepths && row[n] <= TuningConfig.COMPLETION_BUDGET) {
                    for (e in kid.top) {
                        val extra = e.word.lettersKey().length - n
                        if (extra > 0) emit(e, Kind.COMPLETION, row[n], extra)
                    }
                }
                if (rowMin <= budget) visit(kid, d, row, prev)
            }
        }
        visit(root, 0, first, null)
    }

    /**
     * Two words typed without the space, or with a bottom-row letter where the space should
     * be ("ibtried" -> "I tried"). The best split by its rarer word, or null.
     */
    private fun bestSplit(t: String, centers: KeyCenters): Triple<WordEntry, WordEntry, Double>? {
        if (t.length < 4) return null
        val bottomRow = bottomRowLetters(centers)
        var best: Triple<WordEntry, WordEntry, Double>? = null
        var bestScore = Double.MAX_VALUE
        fun consider(left: String, right: String, cost: Double) {
            if (left.isEmpty() || right.isEmpty()) return
            val l = bestExact(left) ?: return
            val r = bestExact(right) ?: return
            val score = TuningConfig.COST_WEIGHT * cost - min(l.frequency, r.frequency) / 1000.0
            if (score < bestScore) {
                bestScore = score
                best = Triple(l, r, cost)
            }
        }
        for (i in 1 until t.length) {
            // Missing space: both halves at least 2 letters, so "a"/"i" alone never split a word.
            if (i >= 2 && t.length - i >= 2) consider(t.substring(0, i), t.substring(i), TuningConfig.SPLIT_COST)
            if (i < t.length - 1 && t[i] in bottomRow) consider(t.substring(0, i), t.substring(i + 1), TuningConfig.SPLIT_COST)
        }
        return best
    }

    /** Letters on the row just above the space bar. */
    private fun bottomRowLetters(centers: KeyCenters): Set<Char> {
        if (centers.isEmpty()) return setOf('v', 'b', 'n')
        val maxY = centers.values.maxOf { it.second }
        return centers.filter { it.value.second >= maxY - 0.5f && it.key in 'a'..'z' }.keys
    }

    /**
     * One word made of the word before and the one being typed, when at least one of them is
     * not a word on its own ("aujourd" + "hui" -> "aujourd'hui"). For a chip only.
     */
    fun mergeWith(previous: String, typed: String): String? {
        if (previous.isEmpty() || typed.isEmpty()) return null
        if (isWord(previous) && isWord(typed)) return null
        val entry = bestExact((previous + typed).lettersKey()) ?: return null
        return formatCase(entry.word, caseOf(previous))
    }

    // --- Case and accents ---

    private enum class Caps { NONE, FIRST, ALL }

    private fun caseOf(typed: String): Caps {
        val letters = typed.filter { it.isLetter() }
        return when {
            letters.length >= 2 && letters.all { it.isUpperCase() } -> Caps.ALL
            letters.firstOrNull()?.isUpperCase() == true -> Caps.FIRST
            else -> Caps.NONE
        }
    }

    private fun formatCase(word: String, caps: Caps): String = when (caps) {
        Caps.ALL -> word.uppercase()
        Caps.FIRST -> word.replaceFirstChar { it.uppercaseChar() }
        Caps.NONE -> word
    }

    /** Accents the user typed that the word does not have at that place. Missing accents are free. */
    private fun accentPenalty(typed: String, word: String): Double {
        var count = 0
        val w = word.lowercase()
        for ((i, ch) in typed.lowercase().withIndex()) {
            if (ch in 'a'..'z' || !ch.isLetter()) continue
            if (w.getOrNull(i) != ch && ch !in w) count++
        }
        return count * TuningConfig.ACCENT_MISMATCH
    }

    private fun elisionIndex(token: String, elision: Boolean): Int {
        if (!elision) return 0
        val i = maxOf(token.lastIndexOf('\''), token.lastIndexOf('’'))
        return if (i in 1..3 && i < token.length) i + 1 else 0
    }

    // --- Swipe ---

    private fun swipeKey(first: Char, last: Char) = (first - 'a') * 32 + (last - 'a')

    /**
     * Swipe (gesture) decoding, deterministic: candidates are words whose first and last
     * letters are on keys near where the finger started and ended. Each candidate's ideal path
     * (key centre to key centre, doubled letters collapsed) is resampled like the gesture and
     * compared point by point. Cost = mean distance in key widths + start/end key distance
     * - a small frequency bonus. Points and centres in the same units; [keyWidth] in them.
     */
    fun predictSwipe(
        points: List<Pair<Float, Float>>,
        keyCenters: KeyCenters,
        keyWidth: Float,
        limit: Int = 5
    ): List<String> {
        if (points.size < 2 || keyCenters.isEmpty() || keyWidth <= 0f) return emptyList()
        val radius = keyWidth * 1.3f
        val startKeys = keysNear(points.first(), keyCenters, radius)
        val endKeys = keysNear(points.last(), keyCenters, radius)
        val gesture = resample(points, SWIPE_SAMPLES)
        val gestureLength = pathLength(points)
        val best = HashMap<String, Double>()
        for (a in startKeys) {
            for (b in endKeys) {
                val bucket = swipeIndex[swipeKey(a, b)] ?: continue
                for (entry in bucket) {
                    val ideal = ArrayList<Pair<Float, Float>>()
                    var prev = ' '
                    var ok = true
                    for (c in entry.word.lettersKey()) {
                        if (c == prev) continue
                        val centre = keyCenters[c]
                        if (centre == null) { ok = false; break }
                        ideal.add(centre)
                        prev = c
                    }
                    if (!ok || ideal.size < 2) continue
                    val idealLength = pathLength(ideal)
                    if (idealLength > gestureLength * 2.5f + keyWidth || idealLength * 2.5f + keyWidth < gestureLength) continue
                    val path = resample(ideal, SWIPE_SAMPLES)
                    var d = 0.0
                    for (i in 0 until SWIPE_SAMPLES) {
                        d += hypot(gesture[i].first - path[i].first, gesture[i].second - path[i].second)
                    }
                    // Where the finger starts and lifts is the most reliable part of a swipe.
                    val ends = hypot(points.first().first - ideal.first().first, points.first().second - ideal.first().second) +
                        hypot(points.last().first - ideal.last().first, points.last().second - ideal.last().second)
                    val cost = d / SWIPE_SAMPLES / keyWidth + SWIPE_END_WEIGHT * ends / keyWidth -
                        SWIPE_FREQ_WEIGHT * entry.frequency / 1000.0
                    val prevCost = best[entry.word]
                    if (prevCost == null || cost < prevCost) best[entry.word] = cost
                }
            }
        }
        return best.entries.sortedWith(compareBy<Map.Entry<String, Double>> { it.value }.thenBy { it.key }).take(limit).map { it.key }
    }

    private fun keysNear(p: Pair<Float, Float>, centers: KeyCenters, radius: Float): List<Char> =
        centers.entries
            .map { it.key to hypot(p.first - it.value.first, p.second - it.value.second) }
            .filter { it.second <= radius && it.first in 'a'..'z' }
            .sortedBy { it.second }
            .take(3)
            .map { it.first }
            .ifEmpty { listOfNotNull(centers.minByOrNull { hypot(p.first - it.value.first, p.second - it.value.second) }?.key) }

    private fun pathLength(p: List<Pair<Float, Float>>): Float {
        var l = 0f
        for (i in 1 until p.size) l += hypot(p[i].first - p[i - 1].first, p[i].second - p[i - 1].second)
        return l
    }

    /** [n] points evenly spaced along the polyline [p]. */
    private fun resample(p: List<Pair<Float, Float>>, n: Int): List<Pair<Float, Float>> {
        val total = pathLength(p)
        if (total == 0f) return List(n) { p.first() }
        val step = total / (n - 1)
        val out = ArrayList<Pair<Float, Float>>(n)
        out.add(p.first())
        var carried = 0f
        var i = 1
        var prev = p.first()
        while (i < p.size && out.size < n) {
            val cur = p[i]
            val seg = hypot(cur.first - prev.first, cur.second - prev.second)
            if (carried + seg >= step && seg > 0f) {
                val t = (step - carried) / seg
                val q = (prev.first + t * (cur.first - prev.first)) to (prev.second + t * (cur.second - prev.second))
                out.add(q)
                prev = q
                carried = 0f
            } else {
                carried += seg
                prev = cur
                i++
            }
        }
        while (out.size < n) out.add(p.last())
        return out
    }

    private companion object {
        const val SWIPE_SAMPLES = 32
        const val SWIPE_FREQ_WEIGHT = 0.15
        const val SWIPE_END_WEIGHT = 0.5
    }
}
