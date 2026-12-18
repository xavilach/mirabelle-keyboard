package com.mirabelle.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo

/** Policy flags derived once per field from Android's [EditorInfo]. */
data class FieldPolicy(
    val isSensitive: Boolean,
    val numeric: Boolean,
    val incognito: Boolean,
    val noSuggestions: Boolean,
    val isTypingGame: Boolean
) {
    /** Suppress suggestions, Space correction, swipe and next-letter hints. */
    val suppressSuggestions: Boolean get() = isSensitive || noSuggestions

    companion object {
        private val SENSITIVE_TEXT_VARIATIONS = setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI
        )

        fun of(packageName: String, info: EditorInfo?): FieldPolicy {
            val inputType = info?.inputType ?: 0
            val inputClass = inputType and InputType.TYPE_MASK_CLASS
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            val numeric = inputClass == InputType.TYPE_CLASS_NUMBER ||
                inputClass == InputType.TYPE_CLASS_PHONE ||
                inputClass == InputType.TYPE_CLASS_DATETIME
            val isSensitive = inputClass == InputType.TYPE_CLASS_NUMBER ||
                inputClass == InputType.TYPE_CLASS_PHONE ||
                (inputClass == InputType.TYPE_CLASS_TEXT && variation in SENSITIVE_TEXT_VARIATIONS)
            val incognito = ((info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
            val noSuggestions = inputClass == InputType.TYPE_CLASS_TEXT &&
                (inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
            val isTypingGame = UsageLogger.isTypingGameField(packageName, info)
            return FieldPolicy(isSensitive, numeric, incognito, noSuggestions, isTypingGame)
        }
    }
}
