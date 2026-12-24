package com.mirabelle.keyboard

import android.icu.text.BreakIterator
import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.mirabelle.keyboard.engine.DeterministicPredictor
import com.mirabelle.keyboard.engine.KeyLayouts
import com.mirabelle.keyboard.engine.PersonalWords
import java.util.Locale

/** Pure text, cursor-range and field-label helpers extracted from [BilingualImeService]. */
internal object TextHelpers {

    fun isWordChar(c: Char): Boolean = c.isLetter() || c == '\'' || c == '’' || c == '-'

    /** Auto-capitalise only when the text field itself asks for it (visible on the Shift key). */
    fun wantsAutoCaps(info: EditorInfo?): Boolean {
        val type = info?.inputType ?: return false
        if ((type and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
        return type and (
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_CAP_WORDS or
                InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            ) != 0
    }

    /** The field asks for capitals only (K-12). */
    fun wantsAllCaps(info: EditorInfo?): Boolean =
        wantsAutoCaps(info) && (info?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS != 0

    /** The action Enter shows and does (K-13), or null for a new line. */
    fun enterAction(info: EditorInfo?): Int? {
        val options = info?.imeOptions ?: 0
        if (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return null
        return (options and EditorInfo.IME_MASK_ACTION)
            .takeIf { it in EditorInfo.IME_ACTION_GO..EditorInfo.IME_ACTION_PREVIOUS }
    }

    fun enterLabel(info: EditorInfo?, isFrench: Boolean): String = when (enterAction(info)) {
        EditorInfo.IME_ACTION_SEND -> if (isFrench) "Envoyer" else "Send"
        EditorInfo.IME_ACTION_SEARCH -> "🔍"
        EditorInfo.IME_ACTION_GO -> if (isFrench) "OK" else "Go"
        EditorInfo.IME_ACTION_NEXT -> "⇥"
        EditorInfo.IME_ACTION_DONE -> "✔"
        EditorInfo.IME_ACTION_PREVIOUS -> "⇤"
        else -> "↵"
    }

    /**
     * How far back each word before the cursor starts, nearest first: "a bc d " -> [2, 5, 7]
     * (each word with the spaces after it).
     */
    fun wordStartsBefore(text: String): IntArray {
        val out = ArrayList<Int>()
        var i = text.length
        while (i > 0) {
            while (i > 0 && text[i - 1].isWhitespace()) i--
            if (i == 0) break
            while (i > 0 && !text[i - 1].isWhitespace()) i--
            out.add(text.length - i)
        }
        return out.toIntArray()
    }

    /** Length in chars of the last user-perceived character of [text] (1 for plain text). */
    fun lastGraphemeLength(text: String): Int {
        if (text.isEmpty()) return 1
        val it = BreakIterator.getCharacterInstance()
        it.setText(text)
        val end = text.length
        val start = it.preceding(end)
        return if (start == BreakIterator.DONE) 1 else (end - start).coerceAtLeast(1)
    }

    /** The word immediately before [cursor] when nothing word-like follows it, or null. */
    fun wordBeforeCursor(before: String, after: String, cursor: Int): String? {
        if (cursor <= 0 || (after.isNotEmpty() && isWordChar(after[0]))) return null
        var i = before.length
        while (i > 0 && isWordChar(before[i - 1])) i--
        val word = before.substring(i).trimStart('\'', '’', '-')
        if (word.isEmpty() || !word[0].isLetter() || cursor < word.length) return null
        return word
    }

    /** The whole word and its document range when [cursor] sits strictly inside a word, or null. */
    fun wordAroundCursor(before: String, after: String, cursor: Int): Pair<String, IntRange>? {
        if (cursor <= 0 || before.isEmpty() || after.isEmpty()) return null
        if (!isWordChar(before.last()) || !isWordChar(after.first())) return null
        var i = before.length
        while (i > 0 && isWordChar(before[i - 1])) i--
        var j = 0
        while (j < after.length && isWordChar(after[j])) j++
        val head = before.substring(i)
        val lead = head.length - head.trimStart('\'', '’', '-').length
        val word = (head.substring(lead) + after.substring(0, j)).trimEnd('\'', '’', '-')
        if (word.length !in 2..40 || !word[0].isLetter()) return null
        val start = cursor - head.length + lead
        if (start < 0) return null
        return word to (start until start + word.length)
    }

    /**
     * Extracts a single selectable word from [raw], trimming outer spaces/punctuation.
     * Returns `(word, explicitRange)` where `explicitRange` is non-null only when outer characters
     * were trimmed and [selStart]..[selEnd] are known; returns null when invalid or unsafe to trim.
     */
    fun trimSelectedWord(raw: String, selStart: Int, selEnd: Int): Pair<String, IntRange?>? {
        var lead = 0
        while (lead < raw.length && !raw[lead].isLetter()) lead++
        var trail = raw.length
        while (trail > lead && !isWordChar(raw[trail - 1])) trail--
        val selected = raw.substring(lead, trail).trimEnd('\'', '’', '-')
        if (selected.length !in 2..40 || !selected.all(::isWordChar) || !selected[0].isLetter()) return null
        val trimmed = lead > 0 || lead + selected.length < raw.length
        if (!trimmed) return selected to null
        if (selStart < 0 || selEnd <= selStart) return null
        return selected to ((selStart + lead) until (selStart + lead + selected.length))
    }

    /** Next-letter probabilities for [typed] (after a French elision or hyphen, for the stem after it). */
    fun letterProbabilities(typed: String, french: Boolean, predictor: DeterministicPredictor): Map<Char, Double> {
        if (typed.endsWith('-')) return emptyMap()
        val direct = stemProbabilities(typed, french, predictor)
        if (direct.isNotEmpty() || '-' !in typed) return direct
        return stemProbabilities(typed.substringAfterLast('-'), french, predictor)
    }

    private fun stemProbabilities(typed: String, french: Boolean, predictor: DeterministicPredictor): Map<Char, Double> {
        val stem = if (french) {
            val cut = typed.indexOfFirst { it == '\'' || it == '’' }
            if (cut > 0 && typed.substring(0, cut).lowercase(Locale.ROOT) in PersonalWords.ELISIONS) {
                typed.substring(cut + 1)
            } else {
                typed
            }
        } else {
            typed
        }
        return if (stem.isEmpty()) emptyMap() else predictor.nextLetterProbabilities(stem)
    }

    /** The emoji page's faces and emoji, without its ⇧ and ⌫ keys. */
    private val EMOJI_KEYS = KeyLayouts.EMOJI.flatten() - setOf("⇧", "⌫")

    /**
     * [text], or nothing when it holds an emoji or a part of one (P-2, K-8): a key of the emoji
     * page, a surrogate, a pictograph written as one char, a variation selector or a joiner.
     */
    fun redactSurrogates(text: String): String =
        if (text.any(::isEmojiPart) || EMOJI_KEYS.any { it in text }) "" else text

    private fun isEmojiPart(c: Char): Boolean =
        c.isSurrogate() || c == '\uFE0F' || c == '\u200D' || Character.getType(c) == Character.OTHER_SYMBOL.toInt()
}
