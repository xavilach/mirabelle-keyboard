package com.mirabelle.keyboard.engine

/**
 * Auto language (K-16): each word goes to one dictionary, English or French, never a blend.
 * The language that has the typed word wins; a word of both, or of neither, goes where the
 * sentence leans ([lean]), and a word of neither to the language whose best suggestion scores
 * better, with [TuningConfig.AUTO_LANG_LEAN] for the language the sentence leans to.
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
        val isEn = en.isWord(typed)
        val isFr = fr.isWordWithElision(typed, elision = true)
        if (isFr != isEn) return if (isFr) Pick(true, inFrench()) else Pick(false, inEnglish())
        val l = lean(recent)
        val leanFrench = if (l == 0) baseFrench else l > 0
        if (isFr) return if (leanFrench) Pick(true, inFrench()) else Pick(false, inEnglish())
        val f = inFrench()
        val e = inEnglish()
        val fs = f.candidates.firstOrNull()?.score ?: return Pick(false, e)
        val es = e.candidates.firstOrNull()?.score ?: return Pick(true, f)
        val frScore = fs - if (leanFrench) TuningConfig.AUTO_LANG_LEAN else 0.0
        val enScore = es - if (leanFrench) 0.0 else TuningConfig.AUTO_LANG_LEAN
        return if (frScore <= enScore) Pick(true, f) else Pick(false, e)
    }

    /** Positive when [words] lean French (more words only French than only English), negative for English. */
    fun lean(words: List<String>): Int {
        var n = 0
        for (w in words) {
            val isFr = fr.isWordWithElision(w, elision = true)
            val isEn = en.isWord(w)
            if (isFr && !isEn) n++
            if (isEn && !isFr) n--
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
