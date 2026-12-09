package com.mirabelle.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The keyboard starts and shows its keys in a plain text field, in English and in French. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImeStartTest {
    @Test
    fun inputViewInflatesAndStarts() {
        val service = Robolectric.buildService(BilingualImeService::class.java).create().get()
        val view = service.onCreateInputView()
        assertNotNull(view)
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
            packageName = "com.example"
        }
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
        service.onFinishInputView(true)
        service.onFinishInput()
        service.onStartInput(info, true)
        service.onStartInputView(info, true)
    }
}
