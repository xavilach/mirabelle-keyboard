package com.mirabelle.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.mirabelle.keyboard.engine.KeypadKind

/** Policy flags derived once per field from Android's [EditorInfo]. */
data class FieldPolicy(
    val isSensitive: Boolean,
    val keypad: KeypadKind?,
    val bottomLeftKey: String,
    val incognito: Boolean,
    val noSuggestions: Boolean,
    val isTypingGame: Boolean,
    /** A raw key field (`TYPE_NULL`, a terminal): it may have no text to read or delete. */
    val isRaw: Boolean
) {
    /** Suppress suggestions, Space correction, swipe and next-letter hints. */
    val suppressSuggestions: Boolean get() = isSensitive || noSuggestions

    companion object {
        private val EMAIL_VARIATIONS = setOf(
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
        )

        private val SENSITIVE_TEXT_VARIATIONS = EMAIL_VARIATIONS + setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_URI
        )

        fun of(packageName: String, info: EditorInfo?): FieldPolicy {
            val inputType = info?.inputType ?: 0
            val inputClass = inputType and InputType.TYPE_MASK_CLASS
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            val keypad = when (inputClass) {
                InputType.TYPE_CLASS_NUMBER -> {
                    val isPin = variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                    val signed = !isPin && (inputType and InputType.TYPE_NUMBER_FLAG_SIGNED) != 0
                    val decimal = !isPin && (inputType and InputType.TYPE_NUMBER_FLAG_DECIMAL) != 0
                    when {
                        signed && decimal -> KeypadKind.SIGNED_DECIMAL
                        signed -> KeypadKind.SIGNED
                        decimal -> KeypadKind.DECIMAL
                        else -> KeypadKind.DIGITS
                    }
                }
                InputType.TYPE_CLASS_PHONE -> KeypadKind.PHONE
                InputType.TYPE_CLASS_DATETIME -> when (variation) {
                    InputType.TYPE_DATETIME_VARIATION_DATE -> KeypadKind.DATE
                    InputType.TYPE_DATETIME_VARIATION_TIME -> KeypadKind.TIME
                    else -> KeypadKind.DATETIME
                }
                else -> null
            }
            val bottomLeftKey = when {
                inputClass == InputType.TYPE_CLASS_TEXT && variation in EMAIL_VARIATIONS -> "@"
                inputClass == InputType.TYPE_CLASS_TEXT && variation == InputType.TYPE_TEXT_VARIATION_URI -> "/"
                else -> ","
            }
            val isSensitive = inputClass == InputType.TYPE_CLASS_NUMBER ||
                inputClass == InputType.TYPE_CLASS_PHONE ||
                (inputClass == InputType.TYPE_CLASS_TEXT && variation in SENSITIVE_TEXT_VARIATIONS)
            val incognito = ((info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
            val isRaw = inputClass == InputType.TYPE_NULL
            val noSuggestions = isRaw ||
                (inputClass == InputType.TYPE_CLASS_TEXT && (inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0)
            val isTypingGame = UsageLogger.isTypingGameField(packageName, info)
            return FieldPolicy(isSensitive, keypad, bottomLeftKey, incognito, noSuggestions, isTypingGame, isRaw)
        }
    }
}
