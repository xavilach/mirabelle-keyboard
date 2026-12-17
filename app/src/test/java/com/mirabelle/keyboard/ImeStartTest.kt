package com.mirabelle.keyboard

import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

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

    private fun bodyHeight(view: View): Int {
        val body = view.findViewById<View>(R.id.keyboardBody)
        val density = view.resources.displayMetrics.density
        view.measure(
            View.MeasureSpec.makeMeasureSpec((400 * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((2000 * density).toInt(), View.MeasureSpec.AT_MOST)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        return body.measuredHeight
    }

    private fun started(
        info: EditorInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            packageName = "com.example"
        },
        setup: (android.content.SharedPreferences.Editor) -> Unit = {}
    ): Pair<BilingualImeService, View> {
        val service = Robolectric.buildService(BilingualImeService::class.java).create().get()
        service.getSharedPreferences(UsageLogger.PREFS, android.content.Context.MODE_PRIVATE).edit().also(setup).commit()
        val view = service.onCreateInputView()
        service.onStartInput(info, false)
        service.onStartInputView(info, false)
        return service to view
    }

    @Test
    fun theNumberRowSitsAboveTheLettersAndAddsARow() {
        // Spec: K-20
        val (_, plain) = started { it.putBoolean(BilingualImeService.KEY_NUMBER_ROW, false) }
        val (_, withDigits) = started { it.putBoolean(BilingualImeService.KEY_NUMBER_ROW, true) }
        assertEquals(View.GONE, plain.findViewById<View>(R.id.row0).visibility)
        val row0 = withDigits.findViewById<ViewGroup>(R.id.row0)
        assertEquals(View.VISIBLE, row0.visibility)
        assertEquals(10, row0.childCount)
        assertEquals("1", (row0.getChildAt(0) as TextView).text.toString())
        val shorter = bodyHeight(plain)
        val taller = bodyHeight(withDigits)
        assertEquals(shorter * 5.1f / 4.1f, taller.toFloat(), 2f)
        // The letter keys keep their height.
        assertEquals(plain.findViewById<View>(R.id.row1).height.toFloat(), withDigits.findViewById<View>(R.id.row1).height.toFloat(), 2f)
    }

    @Test
    fun theSizeSettingScalesTheKeyboard() {
        // Spec: K-21
        val (_, normal) = started { it.putInt(BilingualImeService.KEY_SIZE, 100) }
        val (_, big) = started { it.putInt(BilingualImeService.KEY_SIZE, 120) }
        assertEquals(bodyHeight(normal) * 1.2f, bodyHeight(big).toFloat(), 2f)
    }

    @Test
    fun eachLanguageUsesItsOwnLayout() {
        // Spec: K-19
        val (_, french) = started {
            it.putBoolean(BilingualImeService.KEY_FRENCH, true)
            it.putString(BilingualImeService.KEY_LAYOUT_FR, "BEPO")
        }
        assertEquals("b", firstKey(french))
        val (_, english) = started { it.putBoolean(BilingualImeService.KEY_FRENCH, false) }
        assertEquals("q", firstKey(english))
        val (_, azertyEnglish) = started { it.putString(BilingualImeService.KEY_LAYOUT_EN, "AZERTY") }
        assertEquals("a", firstKey(azertyEnglish))
        // Both languages have their own layout, QWERTY unless picked, whatever language was before.
        val (_, both) = started {
            it.putBoolean(BilingualImeService.KEY_FRENCH, true)
            it.putBoolean(BilingualImeService.KEY_AUTO_LANG, true)
        }
        assertEquals("q", firstKey(both))
        val (_, bepoBoth) = started {
            it.putBoolean(BilingualImeService.KEY_AUTO_LANG, true)
            it.putString(BilingualImeService.KEY_LAYOUT_BOTH, "BEPO")
        }
        assertEquals("b", firstKey(bepoBoth))
    }

    @Test
    fun theLanguageLastPickedIsUsed() {
        // Spec: K-1
        val (_, english) = started { it.putBoolean(BilingualImeService.KEY_FRENCH, false) }
        val (_, french) = started { it.putBoolean(BilingualImeService.KEY_FRENCH, true) }
        assertEquals("q", firstKey(english))
        assertEquals("a", firstKey(french))
        assertEquals("◂   FR   ▸", spaceText(french))
    }

    @Test
    fun holdingEnterPicksTheLanguage() {
        // Spec: K-1, K-13
        val (service, view) = started { }
        // In a window, so the row is placed where Enter really is (at the right edge).
        Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(view)
        ShadowLooper.idleMainLooper()
        val enter = view.findViewById<View>(R.id.btnEnter)
        val cell = enter.width.toFloat()
        val x = enter.width / 2f
        val y = enter.height / 2f
        val t = SystemClock.uptimeMillis()
        enter.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        // Enter is at the right edge: the row runs leftwards, EN under the finger, then FR.
        enter.dispatchTouchEvent(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, x - cell, y, 0))
        enter.dispatchTouchEvent(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x - cell, y, 0))
        assertEquals("a", firstKey(view))
        assertEquals("◂   FR   ▸", spaceText(view))
        val prefs = service.getSharedPreferences(UsageLogger.PREFS, android.content.Context.MODE_PRIVATE)
        assertTrue(prefs.getBoolean(BilingualImeService.KEY_FRENCH, false))
    }

    @Test
    fun aLoggedFieldTintsTheMirabelleKeyAndNothingElse() {
        // Spec: K-4, P-2
        val gameInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            packageName = "com.mirabelle.keyboard"
            privateImeOptions = UsageLogger.TYPING_GAME_IME_OPTION
        }
        try {
            UsageLogger.setRecording(false)
            val (_, plain) = started(info = gameInfo)
            assertFalse(plain.findViewById<View>(R.id.btnSymbols).isActivated)

            UsageLogger.setRecording(true)
            val (_, otherApp) = started()
            assertFalse(otherApp.findViewById<View>(R.id.btnSymbols).isActivated)

            val (_, logged) = started(info = gameInfo)
            assertTrue(logged.findViewById<View>(R.id.btnSymbols).isActivated)
            assertEquals(spaceText(plain), spaceText(logged))
            assertEquals("◂   EN   ▸", spaceText(logged))
        } finally {
            UsageLogger.setRecording(false)
        }
    }

    @Test
    fun autoLanguageShowsOnlyTheSlideOnSpace() {
        // Spec: K-4, K-16
        val (_, view) = started { it.putBoolean(BilingualImeService.KEY_AUTO_LANG, true) }
        assertEquals("◂   ▸", spaceText(view))
    }

    @Test
    fun enterNamesTheLanguageItsHoldPicksFrom() {
        // Spec: K-1
        val (_, view) = started { it.putBoolean(BilingualImeService.KEY_FRENCH, true).putBoolean(BilingualImeService.KEY_AUTO_LANG, false) }
        assertEquals("FR", view.findViewById<KeyButton>(R.id.btnEnter).cornerHint)
        val (_, both) = started { it.putBoolean(BilingualImeService.KEY_AUTO_LANG, true) }
        assertEquals("∅", both.findViewById<KeyButton>(R.id.btnEnter).cornerHint)
    }

    @Test
    fun holdingTheMirabelleKeyOpensSettings() {
        // Spec: K-15
        val (_, view) = started { }
        val symbols = view.findViewById<View>(R.id.btnSymbols)
        val t = SystemClock.uptimeMillis()
        symbols.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 1f, 1f, 0))
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        symbols.dispatchTouchEvent(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, 1f, 1f, 0))
        val started = Shadows.shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals(SettingsActivity::class.java.name, started?.component?.className)
        // The hold did not also switch the page.
        assertEquals("q", firstKey(view))
    }

    @Test
    fun swipeTypingCanBeTurnedOff() {
        // Spec: K-2
        val (_, view) = started { it.putBoolean(BilingualImeService.KEY_SWIPE, false) }
        Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(view)
        ShadowLooper.idleMainLooper()
        val area = view.findViewById<SwipeFrameLayout>(R.id.letterArea)
        val key = view.findViewById<ViewGroup>(R.id.row1).getChildAt(2)
        val at = IntArray(2)
        key.getLocationInWindow(at)
        assertFalse(area.canSwipe(at[0] + key.width / 2f, at[1] + key.height / 2f))
    }

    private fun spaceText(view: View): String = view.findViewById<TextView>(R.id.btnSpace).text.toString()

    private fun firstKey(view: View): String {
        var v: View = view.findViewById<ViewGroup>(R.id.row1).getChildAt(0)
        while (v is ViewGroup) v = v.getChildAt(0)
        return (v as TextView).text.toString()
    }
}
