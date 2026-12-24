package com.mirabelle.keyboard

import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** What the typing test log says of words deleted by holding Backspace. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WordDeleteLogTest {

    private val app get() = RuntimeEnvironment.getApplication()

    @After
    fun tearDown() {
        UsageLogger.setRecording(false)
        UsageLogger.deleteAll(app)
    }

    private fun find(view: View, text: String): View? = when {
        view is TextView -> view.takeIf { it.text.toString() == text }
        view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it), text) }
        else -> null
    }

    @Test
    fun aDeletedWordIsLoggedByItsLengthOnly() {
        // Spec: P-2
        UsageLogger.deleteAll(app)
        val controller = Robolectric.buildService(BilingualImeService::class.java).create()
        val service = controller.get()
        val view = service.onCreateInputView()
        // The held key first deletes single letters: the line ends with enough of them.
        val text = Editable.Factory.getInstance().newEditable("zibonou " + "x".repeat(60))
        val connection = object : BaseInputConnection(view, true) {
            override fun getEditable(): Editable = text
        }
        android.text.Selection.setSelection(text, text.length)
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            packageName = app.packageName
            privateImeOptions = UsageLogger.TYPING_GAME_IME_OPTION
            initialSelStart = text.length
            initialSelEnd = text.length
        }
        UsageLogger.setRecording(true)
        service.onCreateInputMethodInterface().startInput(connection, info)
        service.onStartInputView(info, false)

        val backspace = find(view, "⌫")!!
        val t = SystemClock.uptimeMillis()
        backspace.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 1f, 1f, 0))
        ShadowLooper.idleMainLooper(20, TimeUnit.SECONDS)
        backspace.dispatchTouchEvent(MotionEvent.obtain(t, t + 20_000, MotionEvent.ACTION_UP, 1f, 1f, 0))
        UsageLogger.setRecording(false)

        assertEquals("", text.toString())
        val events = UsageLogger.tail(app, 100_000).lines().map(::JSONObject).filter { it.getString("e") == "word_delete" }
        assertTrue("$events", events.any { it.getInt("len") == "zibonou ".length })
        for (event in events) assertEquals(setOf("t", "e", "len"), event.keys().asSequence().toSet())
        assertFalse(events.joinToString().contains("zibonou"))
        controller.destroy()
    }
}
