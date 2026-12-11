package com.mirabelle.keyboard.engine

/**
 * Auto language (K-16): each word goes to one dictionary, English or French, never a blend.
 * The sentence's lean ([lean]) counts its words that are clearly more frequent in one language.
 * A typed word of one language only goes there when it is a real word and not a likely start of
 * another ([TuningConfig.AUTO_LANG_SWITCH_LETTERS], [TuningConfig.AUTO_LANG_SWITCH_FREQ]);
 * otherwise the language whose best suggestion scores better wins, with
 * [TuningConfig.AUTO_LANG_LEAN] per word of lean for the language the sentence leans to.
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
        baseFrench: Boolean
    ): Pick {
        fun inFrench() = fr.suggest(typed, touches, keyCenters, elision = true, previous = previous)
        fun inEnglish() = en.suggest(typed, touches, keyCenters, elision = false, previous = previous)
        val l = lean(recent)
        val leanFrench = if (l == 0) baseFrench else l > 0
        val frFreq = fr.frequencyWithElision(typed, elision = true)
        val enFreq = en.frequency(typed)
        if ((frFreq > 0) != (enFreq > 0)) {
            val french = frFreq > 0
            val against = if (french) -l else l
            val strong = typed.length >= TuningConfig.AUTO_LANG_SWITCH_LETTERS ||
                (maxOf(frFreq, enFreq) >= TuningConfig.AUTO_LANG_SWITCH_FREQ && against < TuningConfig.AUTO_LANG_STICK)
            if (strong) return if (french) Pick(true, inFrench()) else Pick(false, inEnglish())
        } else if (frFreq > 0) {
            return if (leanFrench) Pick(true, inFrench()) else Pick(false, inEnglish())
        }
        val f = inFrench()
        val e = inEnglish()
        val fs = f.candidates.firstOrNull()?.score ?: return Pick(false, e)
        val es = e.candidates.firstOrNull()?.score ?: return Pick(true, f)
        val bonus = TuningConfig.AUTO_LANG_LEAN * kotlin.math.abs(l).coerceIn(1, TuningConfig.AUTO_LANG_LEAN_WORDS)
        val frScore = fs - if (leanFrench) bonus else 0.0
        val enScore = es - if (leanFrench) 0.0 else bonus
        return if (frScore <= enScore) Pick(true, f) else Pick(false, e)
    }

    /**
     * Positive when [words] lean French, negative for English: one per word that is at least
     * [TuningConfig.AUTO_LANG_FREQ_MARGIN] more frequent in one language than in the other
     * ("the" is in both dictionaries, but far more English).
     */
    fun lean(words: List<String>): Int {
        var n = 0
        for (w in words) {
            val d = fr.frequencyWithElision(w, elision = true) - en.frequency(w)
            if (d >= TuningConfig.AUTO_LANG_FREQ_MARGIN) n++
            if (d <= -TuningConfig.AUTO_LANG_FREQ_MARGIN) n--
        }
        return n
    }

    companion object {
        private val WORD = Regex("[\\p{L}]+(?:['’][\\p{L}]+)*")
        private const val SENTENCE_END = ".!?…\n"

        /** The last [TuningConfig.AUTO_LANG_WORDS] words of the sentence or line before the cursor. */
        fun recentWords(textBefore: String): List<String> {
            val segment = textBefore.substring(textBefore.indexOfLast { it in SENTENCE_END } + 1)
            return WORD.findAll(segment).map { it.value }.toList().takeLast(TuningConfig.AUTO_LANG_WORDS)
        }
    }
}
