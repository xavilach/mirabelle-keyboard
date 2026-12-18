package com.mirabelle.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo

/**
 * The "Test fields" card of Settings (K-18): one field for each kind of field the keyboard
 * treats differently, with what it should do there as the hint.
 */
object TestFields {
    /** A field: its hint, input type and IME options. */
    data class Field(val hint: String, val inputType: Int, val imeOptions: Int = EditorInfo.IME_ACTION_DONE)

    private const val TEXT = InputType.TYPE_CLASS_TEXT
    private const val NUMBER = InputType.TYPE_CLASS_NUMBER
    private const val DATETIME = InputType.TYPE_CLASS_DATETIME

    val ALL = listOf(
        Field("Sentence: capital at the start, suggestions", TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES),
        Field("Name: Capital On Each Word", TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME or InputType.TYPE_TEXT_FLAG_CAP_WORDS),
        Field("CODE: ALL CAPITALS", TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS),
        Field("lower case, no auto capital", TEXT),
        Field(
            "Message: several lines, Enter = new line",
            TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            EditorInfo.IME_ACTION_NONE
        ),
        Field("No suggestions (the app asks for none)", TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS),
        Field(
            "Incognito: suggestions, never logged",
            TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        ),
        Field("Email: @ key, no suggestions, not logged", TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS),
        Field("URL: / key, no suggestions, Enter = Go", TEXT or InputType.TYPE_TEXT_VARIATION_URI, EditorInfo.IME_ACTION_GO),
        Field("Password: hidden, not logged", TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD),
        Field("Visible password: not logged", TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD),
        Field("PIN: number pad only (0–9), hidden", NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD),
        Field("Number: number pad only (0–9)", NUMBER),
        Field(
            "Decimal, signed: number pad only (0–9, -, .)",
            NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        ),
        Field("Phone: phone keypad only", InputType.TYPE_CLASS_PHONE),
        Field("Date: date keypad only", DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE),
        Field("Time: time keypad only", DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME),
        Field("Search: Enter = 🔍", TEXT, EditorInfo.IME_ACTION_SEARCH),
        Field("Send: Enter = Send", TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, EditorInfo.IME_ACTION_SEND),
        Field("Next: Enter = ⇥ (next field)", TEXT, EditorInfo.IME_ACTION_NEXT)
    )
}
