package com.mirabelle.keyboard.engine

/** The keyboard's pages: the letters, then the alternate pages in the order Shift cycles them. */
enum class KeyPage { LETTERS, SYMBOLS_123, SYMBOLS_MORE, EMOJI }

/** A letter layout; Settings picks one per language (K-19). */
enum class LetterLayout { QWERTY, AZERTY, BEPO }

object KeyLayouts {

    val QWERTY = listOf(
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "'"),
        listOf("⇧", "z", "x", "c", "v", "b", "n", "m", "⌫")
    )

    val AZERTY = listOf(
        listOf("a", "z", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("q", "s", "d", "f", "g", "h", "j", "k", "l", "m"),
        listOf("⇧", "w", "x", "c", "v", "b", "n", "'", "⌫")
    )

    /** BÉPO's letters on three rows of ten keys (è, à, ç and ê by long press, K-19). */
    val BEPO = listOf(
        listOf("b", "é", "p", "o", "v", "d", "l", "j", "z", "w"),
        listOf("a", "u", "i", "e", "c", "t", "s", "r", "n", "m"),
        listOf("⇧", "y", "x", "k", "'", "q", "g", "h", "f", "⌫")
    )

    /** The letter rows of [layout] (K-19). */
    fun letters(layout: LetterLayout): List<List<String>> = when (layout) {
        LetterLayout.QWERTY -> QWERTY
        LetterLayout.AZERTY -> AZERTY
        LetterLayout.BEPO -> BEPO
    }

    /** Each language's layout until Settings picks another: QWERTY for English, AZERTY for French. */
    fun defaultLayout(french: Boolean): LetterLayout = if (french) LetterLayout.AZERTY else LetterLayout.QWERTY

    /** The layout stored under [name] in the preferences; anything unknown is the language's default. */
    fun layoutNamed(name: String?, french: Boolean): LetterLayout =
        LetterLayout.entries.firstOrNull { it.name == name } ?: defaultLayout(french)

    /**
     * Key widths of a row, in keys: ⇧ and ⌫ share what the other keys leave of [width], so the
     * edges line up with a full row (1.5 each beside seven keys, 1 each beside eight).
     */
    fun keyWeights(row: List<String>, width: Int = 10): List<Float> {
        val mods = row.count { it in MODIFIERS }
        val modWidth = if (mods == 0) 0f else maxOf(1f, (width - (row.size - mods)).toFloat() / mods)
        return row.map { if (it in MODIFIERS) modWidth else 1f }
    }

    private val MODIFIERS = setOf("⇧", "⌫")

    val SYMBOLS_123 = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/"),
        listOf("⇧", "*", "\"", "'", ":", ";", "!", "?", "⌫")
    )

    val SYMBOLS_MORE = listOf(
        listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆"),
        listOf("€", "£", "¥", "^", "°", "=", "{", "}", "\\", "%"),
        listOf("⇧", "©", "®", "✓", "[", "]", "<", ">", "⌫")
    )

    /** Common text faces, then the most used emoji. */
    val EMOJI = listOf(
        listOf(":)", ";)", ":D", ":(", ":P", ":/", ":O", "<3", "xD", "^^"),
        listOf("😂", "❤️", "😊", "👍", "🙏", "😭", "😍", "🤔", "😅", "🎉"),
        listOf("⇧", "😉", "🙂", "😢", "😎", "👌", "🔥", "✨", "⌫")
    )

    /** The page a field opens on: `123` for a number, phone or date field, else [textPage], the page last used in a text field (K-5). */
    fun pageForField(numeric: Boolean, textPage: KeyPage): KeyPage = if (numeric) KeyPage.SYMBOLS_123 else textPage

    /** The symbols key: letters ↔ the alternate pages (which open on 123). */
    fun toggleAlternate(page: KeyPage): KeyPage = if (page == KeyPage.LETTERS) KeyPage.SYMBOLS_123 else KeyPage.LETTERS

    /** Shift on an alternate page: 123 → #+= → emoji → 123. On the letters it changes nothing. */
    fun nextAlternate(page: KeyPage): KeyPage = when (page) {
        KeyPage.LETTERS -> KeyPage.LETTERS
        KeyPage.SYMBOLS_123 -> KeyPage.SYMBOLS_MORE
        KeyPage.SYMBOLS_MORE -> KeyPage.EMOJI
        KeyPage.EMOJI -> KeyPage.SYMBOLS_123
    }

    /** The short name an alternate page's Shift key shows for the page it leads to. */
    fun pageName(page: KeyPage): String = when (page) {
        KeyPage.LETTERS -> "abc"
        KeyPage.SYMBOLS_123 -> "123"
        KeyPage.SYMBOLS_MORE -> "#+="
        KeyPage.EMOJI -> "☺"
    }

    /** The rows of a symbol page; empty for letters, whose rows depend on the language. */
    fun symbolRows(page: KeyPage): List<List<String>> = when (page) {
        KeyPage.LETTERS -> emptyList()
        KeyPage.SYMBOLS_123 -> SYMBOLS_123
        KeyPage.SYMBOLS_MORE -> SYMBOLS_MORE
        KeyPage.EMOJI -> EMOJI
    }

    val NUMBER_ROW = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

    /**
     * Long-press accents, French only (shown as small hints on the key). Only letters French
     * writes: no ñ, ä, ö, ü, ÿ, æ. English shows none; the dictionary still turns "cafe" into
     * "café" as a suggestion.
     */
    val ACCENTS_FR = mapOf(
        'a' to "àâ",
        'e' to "éèêë",
        'i' to "îï",
        'o' to "ôœ",
        'u' to "ùû",
        'c' to "ç"
    )
}

/**
 * Key centres in key units (x: key widths, y: rows) for a letter layout, laid out like the
 * keyboard draws it: 9-key letter rows get half a key of margin each side, ⇧ and ⌫ fill the
 * rest of their row ([KeyLayouts.keyWeights]).
 * Used when no real key positions are known yet, and by tests.
 */
object KeyGeometry {
    fun centers(rows: List<List<String>>): Map<Char, Pair<Float, Float>> {
        val out = HashMap<Char, Pair<Float, Float>>()
        val total = rows.first().size.toFloat()
        rows.forEachIndexed { r, keys ->
            val weights = KeyLayouts.keyWeights(keys, rows.first().size)
            val halfOffset = keys.size == 9 && keys.all { it.length == 1 && it[0].isLetter() }
            val rowWidth = weights.sum() + if (halfOffset) 1f else 0f
            val scale = total / rowWidth
            var x = if (halfOffset) 0.5f * scale else 0f
            keys.forEachIndexed { i, k ->
                val w = weights[i] * scale
                if (k.length == 1 && k[0].isLetter()) out[k[0]] = (x + w / 2f) to (r + 0.5f)
                x += w
            }
        }
        return out
    }
}
