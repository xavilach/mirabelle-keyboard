package com.mirabelle.keyboard.engine

/**
 * The space before a mark (W-12, W-20, W-21): the space Space just typed is taken back before
 * `. , ) …` in both languages, and before `? ! : ;` in English. French typography puts a
 * no-break space before `? ! ; »` (narrow, U+202F) and `:` (U+00A0), and after `«`, so the mark
 * never wraps onto a line of its own. With both languages, a mark follows the language picked
 * for the word before it (K-16).
 */
object PunctuationSpace {
    /** Narrow no-break space, before `? ! ; »`. */
    const val NARROW_NBSP = ' '

    /** No-break space, before `:` and after `«`. */
    const val NBSP = ' '

    private val ALWAYS = setOf(".", ",", ")", "…")
    private val ENGLISH_ONLY = setOf("?", "!", ":", ";")
    private val FRENCH_SPACED = setOf("?", "!", ":", ";", "»")

    /** What goes before a mark: [delete] characters before the cursor go, then [insert] is typed. */
    data class Before(val delete: Int, val insert: String) {
        companion object {
            val NONE = Before(0, "")
        }
    }

    /** True when the space before [punct] goes, in French when [french]. */
    fun takesSpace(punct: String, french: Boolean): Boolean = punct in ALWAYS || (!french && punct in ENGLISH_ONLY)

    /** The language of a mark: the keyboard's, or with both languages ([auto]) the last word's. */
    fun french(auto: Boolean, keyboardFrench: Boolean, lastWordFrench: Boolean): Boolean =
        if (auto) lastWordFrench else keyboardFrench

    /**
     * The space to fix before [punct], given [prev], the character before the cursor (null at the
     * start of the field), and whether Space typed it ([spaceJustTyped]).
     */
    fun before(punct: String, french: Boolean, spaceJustTyped: Boolean, prev: Char?): Before {
        if (french && punct in FRENCH_SPACED) {
            val space = (if (punct == ":") NBSP else NARROW_NBSP).toString()
            return when {
                prev == null || prev == NBSP || prev == NARROW_NBSP -> Before.NONE
                prev == ' ' -> Before(1, space)
                punct == "»" && !prev.isWhitespace() && prev != '«' -> Before(0, space)
                prev.isLetter() || prev == ')' || prev == '»' -> Before(0, space)
                else -> Before.NONE
            }
        }
        return if (spaceJustTyped && prev == ' ' && takesSpace(punct, french)) Before(1, "") else Before.NONE
    }

    /** The text a mark types: in French, `«` brings its no-break space. */
    fun text(punct: String, french: Boolean): String = if (french && punct == "«") "«$NBSP" else punct
}
