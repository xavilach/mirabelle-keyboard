package com.mirabelle.keyboard.engine

/** The keyboard's language: English, French, or both, chosen per word (K-16). */
enum class Language(val label: String) {
    EN("EN"),
    FR("FR"),
    BOTH("EN+FR");

    companion object {
        /** The language from the stored switches: [auto] wins, then [french]. */
        fun of(french: Boolean, auto: Boolean): Language = when {
            auto -> BOTH
            french -> FR
            else -> EN
        }
    }
}

/**
 * Enter held (K-1): a row of the languages over the keys, like a letter's accent row, always in
 * the order EN, FR, EN+FR. The language in use is highlighted, under the finger; lifting on
 * another cell picks it.
 */
object LanguageRow {
    val items: List<String> = Language.entries.map { it.label }

    /** The cell of the language in use. */
    fun anchor(current: Language): Int = current.ordinal

    /** The language whose cell is [label], or null. */
    fun picked(label: String?): Language? = Language.entries.firstOrNull { it.label == label }
}
