package com.mirabelle.keyboard.engine

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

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
    var asciiLower = true
    for (i in indices) {
        if (this[i] !in 'a'..'z') {
            asciiLower = false
            break
        }
    }
    if (asciiLower) return this
    val lower = lowercase(Locale.ROOT).replace("œ", "oe").replace("æ", "ae")
    return Normalizer.normalize(lower, Normalizer.Form.NFD).filter { it in 'a'..'z' }
}

/** The bit of [c], a to z, in a set of letters. */
private fun letterBit(c: Char): Int = 1 shl (c - 'a')

private fun normalizeKey(word: String): String = word.lowercase(Locale.ROOT).replace('’', '\'')

/**
 * Deterministic word engine for one language: the same taps on the same text always give the
 * same suggestions. The only words it gets on the phone are the personal ones ([setPersonal]),
 * kept in a small overlay index so learning a word never rebuilds the base dictionary.
 *
 * Words are stored in a trie keyed by their bare letters ([lettersKey]), so "ecole" reaches
 * "école" and "jai" reaches "j'ai" for free. Typing is matched against the trie with a
 * weighted Damerau-Levenshtein distance whose letter costs come from where each tap landed
 * (see [TuningConfig]): a neighbouring key is cheap, a far key is expensive, a doubled or
 * swapped letter is cheap.
 */
class DeterministicPredictor {

    private class IndexedEntry(val entry: WordEntry, val key: String)

    /** Trie node: children in small parallel arrays, the 5 most frequent words below it, the words ending here. */
    private class Node {
        private var keys = CharArray(0)
        private var kids = arrayOfNulls<Node>(0)
        val top = ArrayList<IndexedEntry>(1)
        var exact: ArrayList<IndexedEntry>? = null

        /** The letters found anywhere below this node, one [letterBit] each. */
        var below = 0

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

        fun offerTop(item: IndexedEntry) {
            if (top.any { it.entry.word == item.entry.word }) return
            if (top.size < 5) {
                top.add(item)
            } else if (item.entry.frequency > top.last().entry.frequency) {
                top[top.lastIndex] = item
            } else {
                return
            }
            top.sortByDescending { it.entry.frequency }
        }

        fun addExact(item: IndexedEntry) {
            val list = exact ?: ArrayList<IndexedEntry>(1).also { exact = it }
            if (list.none { it.entry.word == item.entry.word }) {
                list.add(item)
                list.sortByDescending { it.entry.frequency }
            }
        }
    }

    /** Immutable trie, frequency map and swipe buckets, built once and never mutated afterward. */
    private class Index(
        val root: Node,
        val frequencies: HashMap<String, Int>,
        val swipeIndex: HashMap<Int, MutableList<IndexedEntry>>
    ) {
        val isEmpty: Boolean get() = frequencies.isEmpty()

        fun node(key: String): Node? {
            var node = root
            for (c in key) node = node.child(c) ?: return null
            return node
        }

        companion object {
            val EMPTY = Index(Node(), HashMap(), HashMap())

            fun build(entries: Iterable<WordEntry>, skip: Set<String> = emptySet()): Index {
                val root = Node()
                val freqs = HashMap<String, Int>()
                val swipes = HashMap<Int, MutableList<IndexedEntry>>()
                for (entry in entries) {
                    val lower = normalizeKey(entry.word)
                    if (lower in skip) continue
                    val key = entry.word.lettersKey()
                    if (key.isEmpty()) continue
                    val item = IndexedEntry(entry, key)
                    freqs.merge(lower, entry.frequency, ::maxOf)
                    var node = root
                    for ((i, c) in key.withIndex()) {
                        node = node.childOrCreate(c)
                        node.offerTop(item)
                        for (k in i + 1 until key.length) node.below = node.below or letterBit(key[k])
                    }
                    node.addExact(item)
                    if (key.length >= 2) swipes.getOrPut(SwipeDecoder.key(key.first(), key.last())) { ArrayList(4) }.add(item)
                }
                return if (freqs.isEmpty()) EMPTY else Index(root, freqs, swipes)
            }
        }
    }

    /** Base dictionary and personal-word overlay, published together as one atomic snapshot. */
    private class State(val base: Index, val personal: Index)

    @Volatile
    private var state = State(Index.EMPTY, Index.EMPTY)

    /** The personal words, as given to [setPersonal]. Guarded by [this]. */
    private var personalWords: List<String> = emptyList()

    /** Next-word chain for this language, if loaded: used by [suggest] and [predictNext]. */
    @Volatile
    var nextWords: NextWordModel? = null

    /**
     * Whether a token is a word of the other language. Space never corrects such a
     * word: it is a safety check only, the other language is never offered as a suggestion.
     */
    @Volatile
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
        val snap = state
        return model.next(previous, limit * 2)
            .mapNotNull { w -> exactMatch(snap, w.lettersKey(), w)?.word }
            .take(limit)
    }

    @Synchronized
    fun loadDictionary(entries: List<WordEntry>) {
        val baseIndex = Index.build(entries)
        val personalIndex = buildPersonal(baseIndex, personalWords)
        state = State(baseIndex, personalIndex)
    }

    /**
     * The personal dictionary (W-17): each of [words] becomes a word at
     * [TuningConfig.PERSONAL_FREQ], unless the dictionary already has it. Replaces the words
     * given before without rebuilding the base dictionary. A word [other], the other language's
     * predictor, has in its own dictionary stays a word of that language only.
     */
    @Synchronized
    fun setPersonal(words: Collection<String>, other: DeterministicPredictor? = null) {
        val list = words.filter { other == null || !other.isBaseWord(it) }
        if (list == personalWords) return
        personalWords = list
        val baseIndex = state.base
        state = State(baseIndex, buildPersonal(baseIndex, list))
    }

    private fun buildPersonal(baseIndex: Index, words: List<String>): Index {
        if (words.isEmpty()) return Index.EMPTY
        return Index.build(words.map { WordEntry(it, TuningConfig.PERSONAL_FREQ) }, skip = baseIndex.frequencies.keys)
    }

    /** True if [word] is in the dictionary only because it is a personal word. */
    fun isPersonal(word: String): Boolean = normalizeKey(word) in state.personal.frequencies

    /** True if [word] is in the dictionary itself, personal words left out. */
    private fun isBaseWord(word: String): Boolean = normalizeKey(word) in state.base.frequencies

    /** True if [word] is in the dictionary exactly as typed (case-insensitive, accents count). */
    fun isWord(word: String): Boolean = frequency(word) > 0

    /** [word]'s frequency (Zipf × 1000), or 0 when it is not a word. */
    fun frequency(word: String): Int = frequency(state, word)

    private fun frequency(snap: State, word: String): Int {
        val k = normalizeKey(word)
        return snap.base.frequencies[k] ?: snap.personal.frequencies[k] ?: 0
    }

    /** Like [frequency]; with [elision], an elision counts as its stem: "l'école" as "école". */
    fun frequencyWithElision(token: String, elision: Boolean): Int = frequencyWithElision(state, token, elision)

    private fun frequencyWithElision(snap: State, token: String, elision: Boolean): Int {
        val whole = frequency(snap, token)
        if (whole > 0) return whole
        val i = elisionIndex(token, elision)
        return if (i > 0) frequency(snap, token.substring(i)) else 0
    }

    /**
     * The frequency of the most frequent word spelled with [token]'s letters, accents and
     * apostrophes aside: "tres" gives "très"'s, "jai" "j'ai"'s; 0 when there is none.
     */
    fun bareFrequency(token: String): Int = bestExact(state, token.lettersKey())?.frequency ?: 0

    /** Like [bareFrequency]; with [elision], also checks the elision stem ("l'ecole" -> "école"). */
    fun bareFrequencyWithElision(token: String, elision: Boolean): Int {
        val snap = state
        val whole = bestExact(snap, token.lettersKey())?.frequency ?: 0
        if (whole > 0) return whole
        val i = elisionIndex(token, elision)
        return if (i > 0) bestExact(snap, token.substring(i).lettersKey())?.frequency ?: 0 else 0
    }

    /** [token] is a word, or (French) an elision whose stem is a word: "l'école". */
    fun isWordWithElision(token: String, elision: Boolean): Boolean = frequencyWithElision(token, elision) > 0

    private fun exactMatch(snap: State, key: String, word: String): WordEntry? {
        val norm = normalizeKey(word)
        val inBase = snap.base.node(key)?.exact?.firstOrNull { normalizeKey(it.entry.word) == norm }?.entry
        if (inBase != null) return inBase
        if (snap.personal.isEmpty) return null
        return snap.personal.node(key)?.exact?.firstOrNull { normalizeKey(it.entry.word) == norm }?.entry
    }

    /** Most frequent word whose bare letters are exactly [key]. */
    private fun bestExact(snap: State, key: String): WordEntry? {
        val b = snap.base.node(key)?.exact?.firstOrNull()?.entry
        if (snap.personal.isEmpty) return b
        val p = snap.personal.node(key)?.exact?.firstOrNull()?.entry ?: return b
        return if (b == null || p.frequency > b.frequency) p else b
    }

    /**
     * The [n] letters most likely to come next after [prefix] (accents ignored), ranked by the
     * most frequent word each one leads to. Empty if no word starts with [prefix].
     */
    fun nextLetters(prefix: String, n: Int = 3): List<Char> {
        val snap = state
        val key = prefix.lettersKey()
        val best = HashMap<Char, Int>()
        snap.base.node(key)?.forEachChild { c, child -> best[c] = child.top.firstOrNull()?.entry?.frequency ?: 0 }
        if (!snap.personal.isEmpty) {
            snap.personal.node(key)?.forEachChild { c, child ->
                val f = child.top.firstOrNull()?.entry?.frequency ?: 0
                best.merge(c, f, ::maxOf)
            }
        }
        return best.entries.sortedWith(compareByDescending<Map.Entry<Char, Int>> { it.value }.thenBy { it.key })
            .take(n)
            .map { it.key }
    }

    /**
     * How likely each letter is to come next after [prefix] (accents ignored), from the
     * frequencies of the most common words below it. The rest of the probability is "the word
     * is finished", so the values add up to at most 1. Empty if no word starts with [prefix].
     */
    fun nextLetterProbabilities(prefix: String): Map<Char, Double> {
        val snap = state
        val key = prefix.lettersKey()
        fun mass(entries: List<IndexedEntry>) = entries.sumOf { 10.0.pow(it.entry.frequency / 1000.0) }
        val byLetter = HashMap<Char, Double>()
        var exactMass = 0.0
        snap.base.node(key)?.let { n ->
            n.forEachChild { c, child -> byLetter[c] = mass(child.top) }
            exactMass += mass(n.exact ?: emptyList())
        }
        if (!snap.personal.isEmpty) {
            snap.personal.node(key)?.let { n ->
                n.forEachChild { c, child -> byLetter.merge(c, mass(child.top), Double::plus) }
                exactMass += mass(n.exact ?: emptyList())
            }
        }
        val total = byLetter.values.sum() + exactMass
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
     * that often follow them. A token longer than any word ([PersonalWords.MAX_LETTERS]) gets none.
     */
    fun suggest(
        typed: String,
        touches: List<KeyTouch>,
        keyCenters: KeyCenters,
        elision: Boolean,
        limit: Int = 8,
        previous: List<String>? = null
    ): Suggestions {
        if (typed.isEmpty() || typed.length > PersonalWords.MAX_LETTERS) return Suggestions.EMPTY
        val snap = state
        if (typed.endsWith('-') && frequency(snap, typed) == 0) return Suggestions(emptyList(), -1, false)
        val whole = suggestWithPrefix(snap, typed, touches, keyCenters, elision, limit, previous, hyphenCut = 0)
        if (whole.typedIsWord || '-' !in typed) return whole
        val hyphens = typed.count { it == '-' }
        if (whole.candidates.any { it.kind == Kind.CORRECTION && it.word.count { c -> c == '-' } >= hyphens }) return whole
        val hyphenCut = hyphenPrefixIndex(snap, typed, elision)
        if (hyphenCut == 0) return whole
        return suggestWithPrefix(snap, typed, touches, keyCenters, elision, limit, previous, hyphenCut)
    }

    private fun suggestWithPrefix(
        snap: State,
        typed: String,
        touches: List<KeyTouch>,
        keyCenters: KeyCenters,
        elision: Boolean,
        limit: Int,
        previous: List<String>?,
        hyphenCut: Int
    ): Suggestions {
        val elisionCut = elisionIndex(typed.substring(hyphenCut), elision)
        val cut = hyphenCut + elisionCut
        val prefix = typed.substring(0, cut)
        val stem = typed.substring(cut)
        val typedIsWord = frequency(snap, typed) > 0 || (cut > 0 && frequency(snap, stem) > 0)
        if (stem.isEmpty()) return Suggestions(emptyList(), -1, typedIsWord)
        val stemTouches = if (touches.size == typed.length) touches.drop(cut) else emptyList()

        // After an elision the context is the elision itself ("l'" + école).
        val model = nextWords
        val context = when {
            model == null -> emptyMap()
            elisionCut > 0 -> model.followers((previous ?: emptyList()) + normalizeKey(typed.substring(hyphenCut, cut)))
            hyphenCut > 0 -> emptyMap()
            else -> model.followers(previous)
        }
        val sequel = if (cut > 0) null else model?.sequel(previous)
        val normStem = normalizeKey(stem)
        val allRanked = rank(snap, stem, stemTouches, keyCenters, typedIsWord, context, sequel)
            .filter { normalizeKey(it.word) != normStem }
            .map { if (prefix.isEmpty()) it else it.copy(word = prefix + it.word) }
        val ranked = allRanked.take(limit)

        val foreign = stem.lettersKey().length >= TuningConfig.FOREIGN_MIN_LETTERS &&
            isForeignWord?.let { it(typed) || (cut > 0 && it(stem)) } == true
        // "i" -> "I", "i'm" -> "I'm": a word the dictionary only has capitalised, typed in lower case.
        val capital = if (cut == 0) capitalForm(snap, typed) else null
        if (capital != null) {
            val fix = Candidate(capital, Kind.CORRECTION, 0.0, (ranked.firstOrNull()?.score ?: 0.0) - 1.0)
            return Suggestions((listOf(fix) + ranked.filter { it.word != capital }).take(limit), if (limit > 0) 0 else -1, typedIsWord)
        }
        // Check Space rules against the full ranked list so completions cannot push closer corrections past limit (W-3, W-9).
        val chosen = if (typedIsWord) -1 else spaceChoice(allRanked, typed, foreign, prefix.length)
        val space = if (chosen in 0 until limit) chosen else -1
        return Suggestions(ranked, space, typedIsWord)
    }

    /** The dictionary's capitalised spelling of [typed] when it has no lower-case one ("i" -> "I"). */
    private fun capitalForm(snap: State, typed: String): String? {
        if (typed.any { it.isUpperCase() }) return null
        val norm = normalizeKey(typed)
        val key = typed.lettersKey()
        val forms = buildList {
            snap.base.node(key)?.exact?.filter { normalizeKey(it.entry.word) == norm }?.forEach { add(it.entry) }
            if (!snap.personal.isEmpty) {
                snap.personal.node(key)?.exact?.filter { normalizeKey(it.entry.word) == norm }?.forEach { add(it.entry) }
            }
        }
        if (forms.isEmpty() || forms.any { e -> e.word.none { it.isUpperCase() } }) return null
        return forms.first().word
    }

    private fun accented(word: String) = word.count { it.isLetter() && it.lowercaseChar() !in 'a'..'z' }

    /**
     * Index of the correction Space may apply: clearly best, close in length, within budget.
     * [stem] is the whole token as typed, elision included, like the ranked words; its first
     * [prefixLen] characters are the elision or the parts before a hyphen that stay as typed,
     * which every ranked word starts with.
     */
    private fun spaceChoice(ranked: List<Candidate>, stem: String, foreign: Boolean, prefixLen: Int): Int {
        val rule = spaceRule
        val typedKey = stem.lettersKey()
        val typedLetters = typedKey.length
        val corrections = ranked.withIndex().filter { it.value.kind == Kind.CORRECTION }
        val best = corrections.firstOrNull() ?: return -1
        val bestKey = best.value.word.lettersKey()
        // A word of the other language may only gain an apostrophe or accents ("dont" -> "don't").
        if (foreign && bestKey != typedKey) return -1
        // Never drop the first letter typed ("gboard" -> "board", "wfreind" -> "friend"): it was meant.
        if (dropsFirstLetter(stem.substring(prefixLen).lettersKey(), best.value.word.substring(prefixLen).lettersKey())) return -1
        // Never take away an apostrophe or hyphen the user typed ("J'ai" -> "Jai", "a-b" -> "ab").
        if (stem.any { it == '\'' || it == '’' } && best.value.word.none { it == '\'' || it == '’' }) return -1
        if (best.value.word.count { it == '-' } < stem.count { it == '-' }) return -1
        // Never take away an accent the user typed ("Â" -> "A"): it was picked. Changing it is
        // a slip like any other ("aprés" -> "après").
        if (accented(best.value.word) < accented(stem)) return -1
        // The best correction must also stay close to the best suggestion overall (a much likelier
        // completion means the word is probably not finished). Fixed constant keeps W-13 monotonic.
        if (ranked.first() !== best.value && ranked.first().score + TuningConfig.SPACE_MARGIN < best.value.score) return -1
        val letters = bestKey.length
        if (abs(letters - typedLetters) > TuningConfig.SPACE_MAX_LENGTH_DIFF) return -1
        val second = corrections.getOrNull(1)?.value
        if (second != null && second.score - best.value.score < rule.margin) return -1
        // The taps must not point clearly at another word: frequency alone may not win Space.
        val closest = corrections.minOf { it.value.cost }
        if (best.value.cost - closest > rule.slack) return -1
        return best.index
    }

    /**
     * [best] is [typed] without its first letter, other slips aside: one letter shorter, and it
     * starts with the second letter typed. A first key that bounced ("tthe") is no such letter.
     */
    private fun dropsFirstLetter(typed: String, best: String): Boolean =
        typed.length == best.length + 1 && best[0] != typed[0] && best[0] == typed[1]

    /**
     * Score bonus (in Zipf units, like frequency/1000) for a word that often follows the word
     * before: log10(1 + P(w|prev) / P(w)), capped. 0 for a pair never counted, so without
     * context the ranking is unchanged.
     */
    private fun contextBonus(entry: WordEntry, kind: Kind, context: Map<String, Double>): Double {
        if (context.isEmpty()) return 0.0
        val p = context[entry.word.lowercase(Locale.ROOT)] ?: return 0.0
        val unigram = 10.0.pow(entry.frequency / 1000.0 - 9.0)
        // A completion only fills a chip; a correction may also be applied by Space, so its cap is lower.
        val cap = if (kind == Kind.COMPLETION) TuningConfig.CONTEXT_MAX_BONUS_COMPLETION else TuningConfig.CONTEXT_MAX_BONUS
        return min(cap, TuningConfig.CONTEXT_WEIGHT * log10(1.0 + p / unigram))
    }

    private fun rank(
        snap: State,
        stem: String,
        touches: List<KeyTouch>,
        centers: KeyCenters,
        typedIsWord: Boolean,
        context: Map<String, Double> = emptyMap(),
        sequel: String? = null
    ): List<Candidate> {
        val letters = StringBuilder()
        val points = ArrayList<Pair<Float, Float>?>()
        for ((i, ch) in stem.withIndex()) {
            val key = if (ch in 'a'..'z') ch.toString() else ch.toString().lettersKey()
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
        val hasTypedAccent = stem.any { it.isLetter() && it.lowercaseChar() !in 'a'..'z' }
        val stemLower = if (hasTypedAccent) stem.lowercase(Locale.ROOT) else ""

        val best = HashMap<String, Candidate>()
        fun offer(entry: WordEntry, kind: Kind, cost: Double, extraLetters: Int) {
            val c = cost + if (hasTypedAccent) accentPenalty(stemLower, entry.word) else 0.0
            val weighted = when (kind) {
                Kind.COMPLETION -> c + TuningConfig.COMPLETION_PENALTY + TuningConfig.COMPLETION_LETTER_PENALTY * extraLetters
                Kind.SPLIT -> c
                Kind.CORRECTION -> c
            }
            val score = TuningConfig.COST_WEIGHT * weighted - entry.frequency / 1000.0 -
                if (kind == Kind.COMPLETION && sequel != null && entry.word.equals(sequel, ignoreCase = true)) {
                    TuningConfig.SERIES_BONUS
                } else {
                    contextBonus(entry, kind, context)
                }
            val word = formatCase(entry.word, capsMode)
            val prev = best[word]
            if (prev == null) {
                best[word] = Candidate(word, kind, c, score)
                return
            }
            // Keep the correction's own score and cost so completion/series caps cannot leak into Space (W-3).
            best[word] = when {
                prev.kind == Kind.CORRECTION && kind != Kind.CORRECTION -> prev
                kind == Kind.CORRECTION && prev.kind != Kind.CORRECTION -> Candidate(word, Kind.CORRECTION, c, score)
                else -> Candidate(word, prev.kind, min(prev.cost, c), min(prev.score, score))
            }
        }

        search(snap, t, points, centers) { entry, kind, cost, extra -> offer(entry, kind, cost, extra) }
        // Words that often follow the words before and start with what was typed are offered
        // too, even when the trie keeps only more frequent words there ("eight n" -> nine).
        for (w in context.keys) {
            val key = w.lettersKey()
            if (key.length <= n || !key.startsWith(t)) continue
            val entry = exactMatch(snap, key, w) ?: continue
            offer(entry, Kind.COMPLETION, 0.0, key.length - n)
        }
        // A split is offered for a non-word, or for a rare "word" made of two very common ones
        // ("ofthe" is in wordfreq's list).
        val typedFreq = frequency(snap, stem)
        if (!typedIsWord || typedFreq < TuningConfig.RARE_WORD) {
            val split = bestSplit(snap, t, centers)?.takeIf { (l, r, _) ->
                !typedIsWord || min(l.frequency, r.frequency) >= TuningConfig.COMMON_WORD
            }
            split?.let { (l, r, cost) ->
                val word = formatCase(l.word, capsMode) + " " + formatCase(r.word, if (capsMode == Caps.ALL) Caps.ALL else Caps.NONE)
                val score = TuningConfig.COST_WEIGHT * cost - min(l.frequency, r.frequency) / 1000.0
                best[word] = Candidate(word, Kind.SPLIT, cost, score)
            }
        }
        return best.values.sortedWith(compareBy<Candidate> { it.score }.thenBy { it.word })
    }

    /** Walks the base trie (and personal overlay, if non-empty) within the edit budget. */
    private fun search(
        snap: State,
        t: String,
        points: List<Pair<Float, Float>?>,
        centers: KeyCenters,
        emit: (WordEntry, Kind, Double, Int) -> Unit
    ) {
        val n = t.length
        val budget = TuningConfig.budget(n)
        fun tapCost(p: Pair<Float, Float>?, q: Pair<Float, Float>?): Double {
            if (p == null || q == null) return TuningConfig.SUB_FAR
            val d = hypot(p.first - q.first, p.second - q.second).toDouble()
            if (d <= 1.0) return TuningConfig.SUB_NEAR * d
            return min(TuningConfig.SUB_FAR, TuningConfig.SUB_NEAR + TuningConfig.SUB_SLOPE * (d - 1.0))
        }
        // BÉPO has a key of its own for "é", which types an "e" as well as the "e" key does (K-19).
        val acuteKey = centers['é']
        val sub = Array(n) { j ->
            DoubleArray(26) { k ->
                val c = 'a' + k
                when {
                    c == t[j] -> 0.0
                    c == 'e' && acuteKey != null -> min(tapCost(points[j], centers[c]), tapCost(points[j], acuteKey))
                    else -> tapCost(points[j], centers[c])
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
        // The least a typed letter costs when the word has no such letter to match it.
        val unmatched = DoubleArray(n) { j ->
            var least = ins[j]
            for (k in 0 until 26) if ('a' + k != t[j]) least = min(least, sub[j][k])
            least
        }
        val first = DoubleArray(n + 1)
        for (j in 1..n) first[j] = first[j - 1] + ins[j - 1]
        val word = CharArray(n + 12)
        val rows = Array(word.size) { DoubleArray(n + 1) }
        val completionDepths = maxOf(1, n - 1)..(n + 1)
        // Each letter more or less than typed costs at least one insertion or deletion, so a cell
        // further than this from the diagonal is over every budget: it is never computed.
        val cheapestShift = min(TuningConfig.INSERT_DOUBLE, TuningConfig.DELETE_DOUBLE)
        val band = (max(budget, TuningConfig.COMPLETION_BUDGET) / cheapestShift).toInt()

        /**
         * Whether a word below [node], reached by the letter [c], can end within the budget: from a
         * cell of [row], or from the first half of a swap whose second half is the next letter
         * ("fo" on the way to "of"), each typed letter left that is nowhere below costs its least.
         */
        fun reachable(node: Node, c: Char, row: DoubleArray, prev: DoubleArray, from: Int, to: Int): Boolean {
            var left = budget + ROUNDING
            for (j in n downTo from - 1) {
                if (j <= to && row[j] <= left) return true
                if (j in max(from, 2)..to && t[j - 1] == c && prev[j - 2] + TuningConfig.TRANSPOSE <= left) return true
                if (j > 0 && node.below and letterBit(t[j - 1]) == 0) left -= unmatched[j - 1]
                if (left < 0.0) return false
            }
            return false
        }

        fun visit(node: Node, depth: Int, prev: DoubleArray, prevPrev: DoubleArray?) {
            if (depth >= word.size) return
            val row = rows[depth]
            val from = max(1, depth + 1 - band)
            val to = min(n, depth + 1 + band)
            node.forEachChild { c, kid ->
                val del = if (depth > 0 && word[depth - 1] == c) TuningConfig.DELETE_DOUBLE else TuningConfig.DELETE
                val ci = c - 'a'
                row[from - 1] = if (from == 1) prev[0] + del else Double.POSITIVE_INFINITY
                for (j in from..to) {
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
                }
                if (to < n) row[to + 1] = Double.POSITIVE_INFINITY
                word[depth] = c
                val d = depth + 1
                val whole = if (to == n) row[n] else Double.POSITIVE_INFINITY
                val exact = kid.exact
                if (exact != null && whole <= budget) for (e in exact) emit(e.entry, Kind.CORRECTION, whole, 0)
                if (d in completionDepths && whole <= TuningConfig.COMPLETION_BUDGET) {
                    for (e in kid.top) {
                        val extra = e.key.length - n
                        if (extra > 0) emit(e.entry, Kind.COMPLETION, whole, extra)
                    }
                }
                if (reachable(kid, c, row, prev, from, to)) visit(kid, d, row, prev)
            }
        }
        visit(snap.base.root, 0, first, null)
        if (!snap.personal.isEmpty) visit(snap.personal.root, 0, first, null)
    }

    /**
     * Two words typed without the space, or with a bottom-row letter where the space should
     * be ("ibtried" -> "I tried"). The best split by its rarer word, or null.
     */
    private fun bestSplit(snap: State, t: String, centers: KeyCenters): Triple<WordEntry, WordEntry, Double>? {
        if (t.length < 4) return null
        val bottomRow = bottomRowLetters(centers)
        var best: Triple<WordEntry, WordEntry, Double>? = null
        var bestScore = Double.MAX_VALUE
        fun consider(left: String, right: String, cost: Double) {
            if (left.isEmpty() || right.isEmpty()) return
            val l = bestExact(snap, left) ?: return
            val r = bestExact(snap, right) ?: return
            val score = TuningConfig.COST_WEIGHT * cost - min(l.frequency, r.frequency) / 1000.0
            if (score < bestScore) {
                bestScore = score
                best = Triple(l, r, cost)
            }
        }
        for (i in 1 until t.length) {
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
        val snap = state
        if (frequency(snap, previous) > 0 && frequency(snap, typed) > 0) return null
        val entry = bestExact(snap, (previous + typed).lettersKey()) ?: return null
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
        Caps.ALL -> word.uppercase(Locale.ROOT)
        Caps.FIRST -> word.replaceFirstChar { it.uppercaseChar() }
        Caps.NONE -> word
    }

    /** Accented characters in [typedLower] that do not appear in [word]. Missing accents are free. */
    private fun accentPenalty(typedLower: String, word: String): Double {
        var count = 0
        val w = word.lowercase(Locale.ROOT)
        for (ch in typedLower) {
            if (ch in 'a'..'z' || !ch.isLetter()) continue
            if (ch !in w) count++
        }
        return count * TuningConfig.ACCENT_MISMATCH
    }

    private fun hyphenPrefixIndex(snap: State, typed: String, elision: Boolean): Int {
        val dash = typed.lastIndexOf('-')
        if (dash <= 0 || frequency(snap, typed) > 0) return 0
        val head = typed.substring(0, dash)
        return if (head.split('-').all { it.isNotEmpty() && frequencyWithElision(snap, it, elision) > 0 }) dash + 1 else 0
    }

    private fun elisionIndex(token: String, elision: Boolean): Int {
        if (!elision) return 0
        val i = token.indexOfFirst { it == '\'' || it == '’' }
        return if (i > 0 && token.substring(0, i).lowercase(Locale.ROOT) in PersonalWords.ELISIONS) i + 1 else 0
    }

    // --- Swipe ---

    fun predictSwipe(
        points: List<Pair<Float, Float>>,
        keyCenters: KeyCenters,
        keyWidth: Float,
        limit: Int = SwipeDecoder.LIMIT
    ): List<String> = swipeMatches(points, keyCenters, keyWidth, limit).map { it.word }

    /** The words that fit the path best, with their costs (see [SwipeDecoder]). */
    internal fun swipeMatches(
        points: List<Pair<Float, Float>>,
        keyCenters: KeyCenters,
        keyWidth: Float,
        limit: Int = SwipeDecoder.LIMIT
    ): List<SwipeDecoder.Match> {
        val snap = state
        return SwipeDecoder.decode(points, keyCenters, keyWidth, limit) { k ->
            val baseList = snap.base.swipeIndex[k].orEmpty()
            val personalList = snap.personal.swipeIndex[k].orEmpty()
            (baseList.asSequence() + personalList.asSequence()).map { it.entry to it.key }
        }
    }

    private companion object {
        /** Slack for sums of costs that would be equal without rounding. */
        const val ROUNDING = 1e-9
    }
}
