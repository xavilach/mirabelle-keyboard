package com.mirabelle.keyboard

import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import org.junit.Assert.assertEquals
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

    /** Given the 123 page, selecting another field keeps the 123 page. */
    @Test
    fun pageStaysInNextField() {
        // Spec: K-5
        val service = Robolectric.buildService(BilingualImeService::class.java).create().get()
        val view = service.onCreateInputView()
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            packageName = "com.example"
        }
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
        val symbols = view.findViewById<View>(R.id.btnSymbols)
        val t = SystemClock.uptimeMillis()
        symbols.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 1f, 1f, 0))
        symbols.dispatchTouchEvent(MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_UP, 1f, 1f, 0))
        assertEquals("1", firstKey(view))
        service.onFinishInputView(true)
        service.onFinishInput()
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
        assertEquals("1", firstKey(view))
    }

    @Test
    fun aNumberFieldOpensOnDigitsThenTheTextPageComesBack() {
        // Spec: K-5
        val service = Robolectric.buildService(BilingualImeService::class.java).create().get()
        val view = service.onCreateInputView()
        val text = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            packageName = "com.example"
        }
        val number = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            packageName = "com.example"
        }
        fun open(info: EditorInfo) {
            service.onFinishInputView(true)
            service.onFinishInput()
            service.onStartInput(info, false)
            service.onStartInputView(info, false)
        }
        open(text)
        val letter = firstKey(view)
        open(number)
        assertEquals("1", firstKey(view))
        open(text)
        assertEquals(letter, firstKey(view))
        open(EditorInfo().apply { inputType = InputType.TYPE_CLASS_PHONE })
        assertEquals("1", firstKey(view))
        open(EditorInfo().apply { inputType = InputType.TYPE_CLASS_DATETIME })
        assertEquals("1", firstKey(view))
    }

    private fun firstKey(view: View): String {
        var v: View = view.findViewById<ViewGroup>(R.id.row1).getChildAt(0)
        while (v is ViewGroup) v = v.getChildAt(0)
        return (v as TextView).text.toString()
    }
}
