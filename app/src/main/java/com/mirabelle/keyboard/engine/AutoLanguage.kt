package com.mirabelle.keyboard.engine

/**
 * Auto language (K-16): each word goes to one dictionary, English or French, never a blend.
 * The sentence's lean ([lean]) counts its words that are clearly more frequent in one language.
 * A typed word counts as a word of a language when it spells one of its words, accents and
 * apostrophes aside ("tres" is French "très", "dont" English "don't"); a common English word typed
 * exactly ("ten") is not outranked by a French one with the same letters ("t'en").
 * A typed word of one language only goes there when it is a real word and not a likely start of
 * another ([TuningConfig.AUTO_LANG_SWITCH_LETTERS], [TuningConfig.AUTO_LANG_SWITCH_FREQ]);
 * a word of both languages goes the sentence's way, or, at the start of a sentence, the way it is
 * clearly more frequent (a word as frequent in both follows the sentences before, then the
 * language picked before). Otherwise the language whose best suggestion scores better wins, with
 * [TuningConfig.AUTO_LANG_LEAN] per word of lean for the language the sentence leans to (none at
 * the start of a sentence; a tie keeps the language picked before).
 */
class AutoLanguage(private val en: DeterministicPredictor, private val fr: DeterministicPredictor) {

    /** The word's language and its suggestions from that language alone. */
    class Pick(val french: Boolean, val suggestions: Suggestions)

    fun suggest(
        typed: String,
        touches: List<KeyTouch>,
        keyCenters: KeyCenters,
        recent: List<String>,
        previous: List<String>?,
        baseFrench: Boolean,
        earlier: List<String> = emptyList()
    ): Pick {
        fun inFrench() = fr.suggest(typed, touches, keyCenters, elision = true, previous = previous)
        fun inEnglish() = en.suggest(typed, touches, keyCenters, elision = false, previous = previous)
        val l = lean(recent)
        val leanFrench = leansFrench(l, earlier, baseFrench)
        val (frFreq, enFreq) = frequencies(typed)
        if ((frFreq > 0) != (enFreq > 0)) {
            val french = frFreq > 0
            val against = if (french) -l else l
            val strong = typed.count { it.isLetter() } >= TuningConfig.AUTO_LANG_SWITCH_LETTERS ||
                (maxOf(frFreq, enFreq) >= TuningConfig.AUTO_LANG_SWITCH_FREQ && against < TuningConfig.AUTO_LANG_STICK)
            if (strong) return if (french) Pick(true, inFrench()) else Pick(false, inEnglish())
        } else if (frFreq > 0) {
            val own = clearly(frFreq - enFreq)
            val french = if (l == 0 && own != 0) own > 0 else leanFrench
            return if (french) Pick(true, inFrench()) else Pick(false, inEnglish())
        }
        val f = inFrench()
        val e = inEnglish()
        val fs = f.candidates.firstOrNull()?.score
        val es = e.candidates.firstOrNull()?.score
        if (fs == null && es == null) return if (leanFrench) Pick(true, f) else Pick(false, e)
        if (fs == null) return Pick(false, e)
        if (es == null) return Pick(true, f)
        val bonus = leanBonus(l)
        val frScore = fs - if (leanFrench) bonus else 0.0
        val enScore = es - if (leanFrench) 0.0 else bonus
        val french = if (frScore == enScore) (if (l != 0) l > 0 else baseFrench) else frScore < enScore
        return if (french) Pick(true, f) else Pick(false, e)
    }

    /** A swiped word's language and its words from that language alone, best first (L-9). */
    class SwipePick(val french: Boolean, val words: List<String>)

    /**
     * Reads the path in both dictionaries. The language whose best word costs less takes it, with
     * the lean's bonus in the swipe's cost units; the same best word in both follows the lean, or,
     * with none, goes where it is clearly more frequent.
     */
    fun swipe(
        points: List<Pair<Float, Float>>,
        keyCenters: KeyCenters,
        keyWidth: Float,
        recent: List<String>,
        baseFrench: Boolean,
        earlier: List<String> = emptyList()
    ): SwipePick {
        val f = fr.swipeMatches(points, keyCenters, keyWidth)
        val e = en.swipeMatches(points, keyCenters, keyWidth)
        val l = lean(recent)
        val leanFrench = leansFrench(l, earlier, baseFrench)
        val bestFr = f.firstOrNull()
        val bestEn = e.firstOrNull()
        val french = when {
            bestFr == null && bestEn == null -> leanFrench
            bestFr == null -> false
            bestEn == null -> true
            bestFr.word == bestEn.word -> {
                val (frFreq, enFreq) = frequencies(bestFr.word)
                val own = clearly(frFreq - enFreq)
                if (l == 0 && own != 0) own > 0 else leanFrench
            }
            else -> {
                val bonus = leanBonus(l) * SwipeDecoder.FREQ_WEIGHT
                val frCost = bestFr.cost - if (leanFrench) bonus else 0.0
                val enCost = bestEn.cost - if (leanFrench) 0.0 else bonus
                if (frCost == enCost) leanFrench else frCost < enCost
            }
        }
        return SwipePick(french, (if (french) f else e).map { it.word })
    }

    /** With no lean ([l] = 0), the sentences before decide, then the language picked before. */
    private fun leansFrench(l: Int, earlier: List<String>, baseFrench: Boolean): Boolean =
        if (l != 0) l > 0 else lean(earlier).let { if (it != 0) it > 0 else baseFrench }

    /** Score bonus (Zipf units) for the language the sentence leans to by [l] words. */
    private fun leanBonus(l: Int): Double =
        TuningConfig.AUTO_LANG_LEAN * kotlin.math.abs(l).coerceAtMost(TuningConfig.AUTO_LANG_LEAN_WORDS)

    /**
     * Positive when [words] lean French, negative for English: one per word that is at least
     * [TuningConfig.AUTO_LANG_FREQ_MARGIN] more frequent in one language than in the other
     * ("the" is in both dictionaries, but far more English).
     */
    fun lean(words: List<String>): Int {
        var n = 0
        for (w in words) {
            val (french, english) = frequencies(w)
            n += clearly(french - english)
        }
        return n
    }

    /**
     * [word]'s French and English frequencies. French: as typed, as an elision, or spelled without
     * its accents; English: as typed or without its apostrophe ("dont" as "don't"). A common
     * English word that is French only without its accents ("creation") is clearly more English.
     */
    private fun frequencies(word: String): Pair<Int, Int> {
        val asTypedFr = fr.frequencyWithElision(word, elision = true)
        val asTypedEn = en.frequency(word)
        val french = maxOf(asTypedFr, fr.bareFrequencyWithElision(word, elision = true))
        val english = maxOf(asTypedEn, en.bareFrequency(word))
        val commonEnglish = asTypedFr == 0 &&
            asTypedEn >= TuningConfig.AUTO_LANG_COMMON &&
            word.count { it.isLetter() } >= TuningConfig.FOREIGN_MIN_LETTERS
        return if (commonEnglish) minOf(french, english - TuningConfig.AUTO_LANG_FREQ_MARGIN) to english else french to english
    }

    /** 1 when a frequency gap (French minus English) clearly favours French, -1 English, else 0. */
    private fun clearly(gap: Int) = when {
        gap >= TuningConfig.AUTO_LANG_FREQ_MARGIN -> 1
        gap <= -TuningConfig.AUTO_LANG_FREQ_MARGIN -> -1
        else -> 0
    }

    companion object {
        private val WORD = Regex("[\\p{L}]+(?:['’][\\p{L}]+)*")
        private const val SENTENCE_END = ".!?…\n"

        /** The last [TuningConfig.AUTO_LANG_WORDS] words of the sentence or line before the cursor. */
        fun recentWords(textBefore: String): List<String> {
            val segment = textBefore.substring(textBefore.indexOfLast { it in SENTENCE_END } + 1)
            return WORD.findAll(segment).map { it.value }.toList().takeLast(TuningConfig.AUTO_LANG_WORDS)
        }

        /** The last [TuningConfig.AUTO_LANG_WORDS] words before the sentence or line of the cursor. */
        fun earlierWords(textBefore: String): List<String> {
            val segment = textBefore.substring(0, textBefore.indexOfLast { it in SENTENCE_END } + 1)
            return WORD.findAll(segment).map { it.value }.toList().takeLast(TuningConfig.AUTO_LANG_WORDS)
        }
    }
}
