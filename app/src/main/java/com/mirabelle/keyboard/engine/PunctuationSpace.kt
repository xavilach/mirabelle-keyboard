package com.mirabelle.keyboard.engine

/**
 * The space Space just typed, before a mark (W-12, W-20): taken back before `. , ) …` in both
 * languages, and before `? ! : ;` in English only, since French typography keeps a space there.
 * With both languages, the mark follows the language picked for the word before it (K-16).
 */
object PunctuationSpace {
    private val ALWAYS = setOf(".", ",", ")", "…")
    private val ENGLISH_ONLY = setOf("?", "!", ":", ";")

    /** True when the space before [punct] goes, in French when [french]. */
    fun takesSpace(punct: String, french: Boolean): Boolean = punct in ALWAYS || (!french && punct in ENGLISH_ONLY)

    /** The language of a mark: the keyboard's, or with both languages ([auto]) the last word's. */
    fun french(auto: Boolean, keyboardFrench: Boolean, lastWordFrench: Boolean): Boolean =
        if (auto) lastWordFrench else keyboardFrench
}
