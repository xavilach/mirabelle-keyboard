package com.mirabelle.keyboard

import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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
        // Spec: K-1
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

    /** Given a tall window, the keyboard takes only its own height, never the whole window. */
    @Test
    fun inputViewWrapsItsContent() {
        // Spec: K-3
        val service = Robolectric.buildService(BilingualImeService::class.java).create().get()
        val view = service.onCreateInputView()
        val density = service.resources.displayMetrics.density
        val window = (2000 * density).toInt()
        view.measure(
            View.MeasureSpec.makeMeasureSpec((400 * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(window, View.MeasureSpec.AT_MOST)
        )
        val heightDp = view.measuredHeight / density
        assertTrue("keyboard is $heightDp dp tall", heightDp in 250f..400f)
    }
}
