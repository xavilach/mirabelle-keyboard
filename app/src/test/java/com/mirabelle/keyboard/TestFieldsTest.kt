package com.mirabelle.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TestFieldsTest {

    private fun has(predicate: (TestFields.Field) -> Boolean) = TestFields.ALL.any(predicate)
    private fun TestFields.Field.cls() = inputType and InputType.TYPE_MASK_CLASS
    private fun TestFields.Field.variation() = inputType and InputType.TYPE_MASK_VARIATION

    @Test
    fun everyKindOfFieldIsThere() {
        // Spec: K-18
        for (cls in listOf(
            InputType.TYPE_CLASS_TEXT,
            InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_DATETIME
        )) {
            assertTrue("class $cls", has { it.cls() == cls })
        }
        for (variation in listOf(
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        )) {
            assertTrue("variation $variation", has { it.cls() == InputType.TYPE_CLASS_TEXT && it.variation() == variation })
        }
        assertTrue(has { it.cls() == InputType.TYPE_CLASS_NUMBER && it.variation() == InputType.TYPE_NUMBER_VARIATION_PASSWORD })
        for (flag in listOf(
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            InputType.TYPE_TEXT_FLAG_CAP_WORDS,
            InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS,
            InputType.TYPE_TEXT_FLAG_MULTI_LINE,
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        )) {
            assertTrue("flag $flag", has { it.cls() == InputType.TYPE_CLASS_TEXT && it.inputType and flag != 0 })
        }
        assertTrue(has { it.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0 })
        for (action in listOf(
            EditorInfo.IME_ACTION_SEARCH,
            EditorInfo.IME_ACTION_SEND,
            EditorInfo.IME_ACTION_NEXT,
            EditorInfo.IME_ACTION_GO
        )) {
            assertTrue("action $action", has { it.imeOptions and EditorInfo.IME_MASK_ACTION == action })
        }
    }

    @Test
    fun eachFieldSaysWhatItIs() {
        // Spec: K-18
        val hints = TestFields.ALL.map { it.hint }
        assertEquals(hints.size, hints.toSet().size)
        assertTrue(hints.all { it.isNotBlank() })
    }
}
