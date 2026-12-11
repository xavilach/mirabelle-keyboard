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
 * Space held (K-1): a row of the languages over the keys, like a letter's accent row. The
 * language in use is the first cell, under the finger, the others follow in [Language] order;
 * lifting on another cell picks it.
 */
object LanguageRow {
    fun items(current: Language): List<String> =
        listOf(current.label) + Language.entries.filter { it != current }.map { it.label }

    /** The language whose cell is [label], or null. */
    fun picked(label: String?): Language? = Language.entries.firstOrNull { it.label == label }
}
