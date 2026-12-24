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
import com.mirabelle.keyboard.engine.KeypadKind
import java.util.concurrent.TimeUnit
import org.junit.After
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
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** The keyboard starts and shows its keys in a plain text field, in English and in French. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImeStartTest {
    private val controllers = ArrayList<ServiceController<BilingualImeService>>()

    private fun createService(): BilingualImeService =
        Robolectric.buildService(BilingualImeService::class.java).create().also { controllers += it }.get()

    @After
    fun tearDown() {
        controllers.forEach { it.destroy() }
        controllers.clear()
    }

    @Test
    fun inputViewInflatesAndStarts() {
        // Spec: K-1
        val service = createService()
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
        val service = createService()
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
        val service = createService()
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
        val service = createService()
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
        assertEquals(View.GONE, view.findViewById<View>(R.id.qwertyContainer).visibility)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.numberPadContainer).visibility)
        open(text)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.qwertyContainer).visibility)
        assertEquals(View.GONE, view.findViewById<View>(R.id.numberPadContainer).visibility)
        assertEquals(letter, firstKey(view))
        open(EditorInfo().apply { inputType = InputType.TYPE_CLASS_PHONE })
        assertEquals(View.GONE, view.findViewById<View>(R.id.qwertyContainer).visibility)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.numberPadContainer).visibility)
        open(EditorInfo().apply { inputType = InputType.TYPE_CLASS_DATETIME })
        assertEquals(View.GONE, view.findViewById<View>(R.id.qwertyContainer).visibility)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.numberPadContainer).visibility)
        open(text)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.qwertyContainer).visibility)
        assertEquals(letter, firstKey(view))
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
        val service = createService()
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

    @Test
    fun fieldPolicyAdaptsToEachFieldKind() {
        // Spec: K-25
        fun policyOf(type: Int) = FieldPolicy.of("com.example", EditorInfo().apply { inputType = type })

        val pin = policyOf(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        assertEquals(KeypadKind.DIGITS, pin.keypad)
        assertTrue(pin.isSensitive)
        assertTrue(pin.suppressSuggestions)

        assertEquals(KeypadKind.DIGITS, policyOf(InputType.TYPE_CLASS_NUMBER).keypad)
        assertEquals(KeypadKind.SIGNED, policyOf(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED).keypad)
        assertEquals(KeypadKind.DECIMAL, policyOf(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).keypad)
        assertEquals(
            KeypadKind.SIGNED_DECIMAL,
            policyOf(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED).keypad
        )
        assertEquals(
            KeypadKind.DIGITS,
            policyOf(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD or InputType.TYPE_NUMBER_FLAG_DECIMAL).keypad
        )
        assertEquals(KeypadKind.PHONE, policyOf(InputType.TYPE_CLASS_PHONE).keypad)
        assertEquals(KeypadKind.DATE, policyOf(InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE).keypad)
        assertEquals(KeypadKind.TIME, policyOf(InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME).keypad)
        assertEquals(KeypadKind.DATETIME, policyOf(InputType.TYPE_CLASS_DATETIME).keypad)

        val email = policyOf(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        assertEquals(null, email.keypad)
        assertEquals("@", email.bottomLeftKey)
        assertTrue(email.isSensitive)

        val webEmail = policyOf(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
        assertEquals("@", webEmail.bottomLeftKey)

        val url = policyOf(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        assertEquals(null, url.keypad)
        assertEquals("/", url.bottomLeftKey)
        assertTrue(url.isSensitive)

        val text = policyOf(InputType.TYPE_CLASS_TEXT)
        assertEquals(null, text.keypad)
        assertEquals(",", text.bottomLeftKey)

        val password = policyOf(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        assertEquals(null, password.keypad)
        assertEquals(",", password.bottomLeftKey)
    }

    @Test
    fun rawTypeNullFieldsSuppressSuggestionsAndLearning() {
        // Spec: P-5
        val raw = FieldPolicy.of("com.example", EditorInfo().apply { inputType = InputType.TYPE_NULL })
        assertTrue(raw.noSuggestions)
        assertTrue(raw.suppressSuggestions)
        assertEquals(null, raw.keypad)

        val missing = FieldPolicy.of("com.example", null)
        assertTrue(missing.noSuggestions)
        assertTrue(missing.suppressSuggestions)

        val plain = FieldPolicy.of("com.example", EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
        assertFalse(plain.noSuggestions)
        assertFalse(plain.suppressSuggestions)

        val flagged = FieldPolicy.of(
            "com.example",
            EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS }
        )
        assertTrue(flagged.noSuggestions)
        assertTrue(flagged.suppressSuggestions)
    }

    @Test
    fun keyboardAdaptsToFieldTypesAndTypesExpectedCharacters() {
        // Spec: K-25, K-5
        val pinInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_DONE
            packageName = "com.example"
        }
        val decimalSignedInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            imeOptions = EditorInfo.IME_ACTION_DONE
            packageName = "com.example"
        }
        val phoneInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_PHONE
            imeOptions = EditorInfo.IME_ACTION_DONE
            packageName = "com.example"
        }
        val dateInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE
            imeOptions = EditorInfo.IME_ACTION_DONE
            packageName = "com.example"
        }
        val timeInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
            imeOptions = EditorInfo.IME_ACTION_DONE
            packageName = "com.example"
        }
        val dateTimeInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_DATETIME
            imeOptions = EditorInfo.IME_ACTION_DONE
            packageName = "com.example"
        }
        val emailInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            packageName = "com.example"
        }
        val urlInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            packageName = "com.example"
        }
        val textInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            packageName = "com.example"
        }
        val passwordInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            packageName = "com.example"
        }
        val service = createService()
        val view = service.onCreateInputView()
        var lastAction = -1
        val editable = Editable.Factory.getInstance().newEditable("")
        val ic = object : BaseInputConnection(view, true) {
            override fun getEditable(): Editable = editable
            override fun performEditorAction(editorAction: Int): Boolean {
                lastAction = editorAction
                return true
            }
        }
        val im = service.onCreateInputMethodInterface()
        fun open(info: EditorInfo) {
            service.onFinishInputView(true)
            service.onFinishInput()
            im.startInput(ic, info)
            service.onStartInputView(info, false)
        }
        fun allKeys(group: ViewGroup): List<TextView> {
            val out = ArrayList<TextView>()
            fun walk(v: View) {
                if (v is TextView) {
                    out += v
                } else if (v is ViewGroup) {
                    for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
            }
            walk(group)
            return out
        }
        fun tapView(target: View) {
            val t = SystemClock.uptimeMillis()
            target.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 1f, 1f, 0))
            target.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, 1f, 1f, 0))
        }

        open(textInfo)
        val letter = firstKey(view)
        val padContainer = view.findViewById<ViewGroup>(R.id.numberPadContainer)
        val btnComma = view.findViewById<TextView>(R.id.btnComma)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.qwertyContainer).visibility)
        assertEquals(View.GONE, padContainer.visibility)
        assertEquals(",", btnComma.text.toString())

        // PIN field: 3x4 digits-only pad, Enter shows Done with no language hint.
        open(pinInfo)
        assertEquals(View.GONE, view.findViewById<View>(R.id.qwertyContainer).visibility)
        assertEquals(View.VISIBLE, padContainer.visibility)
        val pinKeys = allKeys(padContainer)
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "✔"), pinKeys.map { it.text.toString() })
        assertEquals("", (pinKeys.last() as KeyButton).cornerHint)

        tapView(pinKeys.first { it.text == "1" })
        tapView(pinKeys.first { it.text == "5" })
        tapView(pinKeys.first { it.text == "0" })
        assertEquals("150", editable.toString())
        tapView(pinKeys.first { it.text == "⌫" })
        assertEquals("15", editable.toString())
        tapView(pinKeys.last())
        assertEquals(EditorInfo.IME_ACTION_DONE, lastAction)

        // Signed + decimal number field: includes '-' and '.', plus side Backspace and Enter.
        editable.clear()
        open(decimalSignedInfo)
        val decKeys = allKeys(padContainer)
        assertEquals(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "-", "0", ".", "⌫", "✔"),
            decKeys.map { it.text.toString() }
        )
        tapView(decKeys.first { it.text == "-" })
        tapView(decKeys.first { it.text == "4" })
        tapView(decKeys.first { it.text == "." })
        tapView(decKeys.first { it.text == "2" })
        assertEquals("-4.2", editable.toString())

        // Phone field: 4x4 dialpad with *, #, +, -.
        editable.clear()
        open(phoneInfo)
        val phoneKeys = allKeys(padContainer)
        assertEquals(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#", "+", "-", "⌫", "✔"),
            phoneKeys.map { it.text.toString() }
        )
        tapView(phoneKeys.first { it.text == "+" })
        tapView(phoneKeys.first { it.text == "3" })
        tapView(phoneKeys.first { it.text == "3" })
        assertEquals("+33", editable.toString())

        // Date, time and date-time fields.
        open(dateInfo)
        assertEquals(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "-", "0", "/", "⌫", "✔"),
            allKeys(padContainer).map { it.text.toString() }
        )
        open(timeInfo)
        assertEquals(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", ":", "⌫", "✔"),
            allKeys(padContainer).map { it.text.toString() }
        )
        editable.clear()
        open(dateTimeInfo)
        val dtKeys = allKeys(padContainer)
        tapView(dtKeys.first { it.text == "9" })
        tapView(dtKeys.first { it.text == "␣" })
        tapView(dtKeys.first { it.text == "5" })
        assertEquals("9 5", editable.toString())

        // Email field puts '@' on the bottom row on letters, and restores ',' on alternate pages.
        editable.clear()
        open(emailInfo)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.qwertyContainer).visibility)
        assertEquals(View.GONE, padContainer.visibility)
        assertEquals("@", btnComma.text.toString())
        tapView(btnComma)
        assertEquals("@", editable.toString())
        tapView(view.findViewById(R.id.btnSymbols))
        assertEquals(",", btnComma.text.toString())
        tapView(view.findViewById(R.id.btnSymbols))
        assertEquals("@", btnComma.text.toString())

        // URL field puts '/' on the bottom row on letters.
        editable.clear()
        open(urlInfo)
        assertEquals("/", btnComma.text.toString())
        tapView(btnComma)
        assertEquals("/", editable.toString())

        // Text password field keeps the full keyboard with ','.
        open(passwordInfo)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.qwertyContainer).visibility)
        assertEquals(View.GONE, padContainer.visibility)
        assertEquals(",", btnComma.text.toString())
        assertEquals(letter, firstKey(view))

        // Leaving a keypad back to a text field restores the text page used before.
        open(pinInfo)
        assertEquals(View.VISIBLE, padContainer.visibility)
        open(textInfo)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.qwertyContainer).visibility)
        assertEquals(View.GONE, padContainer.visibility)
        assertEquals(",", btnComma.text.toString())
        assertEquals(letter, firstKey(view))
    }

    @Test
    fun numberPadDoesNotAddNumberRowHeight() {
        // Spec: K-25, K-20
        val pinInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            packageName = "com.example"
        }
        val (_, plainText) = started { it.putBoolean(BilingualImeService.KEY_NUMBER_ROW, false) }
        val (_, pinWithNumberRow) = started(info = pinInfo) { it.putBoolean(BilingualImeService.KEY_NUMBER_ROW, true) }
        assertEquals(bodyHeight(plainText).toFloat(), bodyHeight(pinWithNumberRow).toFloat(), 2f)
    }

    @Test
    fun switchingToSymbolsKeepsPendingFixForPunctuation() {
        // Spec: W-12, K-8
        fun findKey(root: View, label: String): View? {
            if (root is TextView && root.text.toString().equals(label, ignoreCase = true)) return root
            if (root is ViewGroup) {
                for (i in 0 until root.childCount) findKey(root.getChildAt(i), label)?.let { return it }
            }
            return null
        }
        fun tapKey(v: View) {
            val t = SystemClock.uptimeMillis()
            v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 1f, 1f, 0))
            v.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, 1f, 1f, 0))
        }
        fun startTyping(punctAccepts: Boolean): Triple<View, Editable, () -> Unit> {
            val service = createService()
            service.getSharedPreferences(UsageLogger.PREFS, android.content.Context.MODE_PRIVATE).edit()
                .putBoolean(BilingualImeService.KEY_PUNCT_ACCEPTS, punctAccepts)
                .commit()
            val view = service.onCreateInputView()
            val editable = Editable.Factory.getInstance().newEditable("")
            val ic = object : BaseInputConnection(view, true) {
                override fun getEditable(): Editable = editable
            }
            val info = EditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
                packageName = "com.example"
            }
            service.onCreateInputMethodInterface().startInput(ic, info)
            service.onStartInputView(info, false)
            val waitForFix = {
                val deadline = System.currentTimeMillis() + 5_000L
                while (System.currentTimeMillis() < deadline) {
                    ShadowLooper.idleMainLooper()
                    if (spaceText(view).contains("because")) break
                    Thread.sleep(20)
                }
                assertTrue("expected pending fix on Space, got ${spaceText(view)}", spaceText(view).contains("because"))
            }
            return Triple(view, editable, waitForFix)
        }

        // Accepting '?' on the symbols page applies the fix, and Backspace restores what was typed.
        run {
            val (view, editable, waitForFix) = startTyping(punctAccepts = true)
            for (ch in "becaise") tapKey(findKey(view, ch.toString())!!)
            waitForFix()
            tapKey(view.findViewById(R.id.btnSymbols))
            assertEquals("1", firstKey(view))
            findKey(view, "?")!!.performClick()
            ShadowLooper.idleMainLooper()
            assertEquals("because?", editable.toString())
            tapKey(findKey(view, "⌫")!!)
            assertEquals("becaise", editable.toString())
        }

        // With punctAccepts off, '?' commits the raw typing.
        run {
            val (view, editable, waitForFix) = startTyping(punctAccepts = false)
            for (ch in "becaise") tapKey(findKey(view, ch.toString())!!)
            waitForFix()
            tapKey(view.findViewById(R.id.btnSymbols))
            findKey(view, "?")!!.performClick()
            ShadowLooper.idleMainLooper()
            assertEquals("becaise?", editable.toString())
        }

        // Returning from 123 to letters mid-word keeps composing intact.
        run {
            val (view, editable, waitForFix) = startTyping(punctAccepts = true)
            for (ch in "becais") tapKey(findKey(view, ch.toString())!!)
            tapKey(view.findViewById(R.id.btnSymbols))
            tapKey(view.findViewById(R.id.btnSymbols))
            tapKey(findKey(view, "e")!!)
            waitForFix()
            tapKey(view.findViewById(R.id.btnSpace))
            assertEquals("because ", editable.toString())
        }

        // Committing an emoji clears the pending fix so Space afterward never types a stale correction.
        run {
            val (view, editable, waitForFix) = startTyping(punctAccepts = true)
            for (ch in "becaise") tapKey(findKey(view, ch.toString())!!)
            waitForFix()
            tapKey(view.findViewById(R.id.btnSymbols)) // 123
            findKey(view, "#+=")!!.performClick() // #+=
            findKey(view, "☺")!!.performClick() // emoji
            findKey(view, "😂")!!.performClick()
            ShadowLooper.idleMainLooper()
            tapKey(view.findViewById(R.id.btnSpace))
            assertEquals("becaise😂 ", editable.toString())
        }
    }

    @Test
    fun keyByKeyHyphenatedWordReachesEngineWhole() {
        // Spec: W-2, W-7
        val service = createService()
        val view = service.onCreateInputView()
        val editable = Editable.Factory.getInstance().newEditable("")
        val ic = object : BaseInputConnection(view, true) {
            override fun getEditable(): Editable = editable
            override fun getExtractedText(
                request: android.view.inputmethod.ExtractedTextRequest?,
                flags: Int
            ): android.view.inputmethod.ExtractedText = android.view.inputmethod.ExtractedText().apply {
                text = editable.toString()
                selectionStart = android.text.Selection.getSelectionStart(editable)
                selectionEnd = android.text.Selection.getSelectionEnd(editable)
            }
        }
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
            packageName = "com.example"
        }
        service.onCreateInputMethodInterface().startInput(ic, info)
        service.onStartInputView(info, false)
        fun findKey(root: View, label: String): View? {
            if (root is TextView && root.text.toString().equals(label, ignoreCase = true)) return root
            if (root is ViewGroup) {
                for (i in 0 until root.childCount) findKey(root.getChildAt(i), label)?.let { return it }
            }
            return null
        }
        fun tapKey(v: View) {
            val t = SystemClock.uptimeMillis()
            v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 1f, 1f, 0))
            v.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, 1f, 1f, 0))
        }
        for (ch in "good") tapKey(findKey(view, ch.toString())!!)
        tapKey(view.findViewById(R.id.btnSymbols))
        findKey(view, "-")!!.performClick()
        tapKey(view.findViewById(R.id.btnSymbols))
        for (ch in "becaise") tapKey(findKey(view, ch.toString())!!)
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            if (spaceText(view).contains("good-because")) break
            Thread.sleep(20)
        }
        assertTrue("expected good-because on Space, got ${spaceText(view)}", spaceText(view).contains("good-because"))
        tapKey(view.findViewById(R.id.btnSpace))
        assertEquals("good-because ", editable.toString())
    }

    @Test
    fun typingTestFieldOpensOnLettersWhileOtherFieldsKeepPage() {
        // Spec: K-23, K-5
        val service = createService()
        val view = service.onCreateInputView()
        val normal = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            packageName = "com.example"
        }
        val game = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            packageName = "com.mirabelle.keyboard"
            privateImeOptions = UsageLogger.TYPING_GAME_IME_OPTION
        }
        fun tapSymbols() {
            val symbols = view.findViewById<View>(R.id.btnSymbols)
            val t = SystemClock.uptimeMillis()
            symbols.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 1f, 1f, 0))
            symbols.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, 1f, 1f, 0))
        }
        service.onStartInput(normal, false)
        service.onStartInputView(normal, false)
        tapSymbols()
        assertEquals("1", firstKey(view))

        // Typing test opens on letters, even when restarting after ending a sentence on symbols.
        service.onStartInput(game, false)
        service.onStartInputView(game, false)
        assertEquals("q", firstKey(view))
        tapSymbols()
        assertEquals("1", firstKey(view))
        service.onStartInputView(game, true)
        assertEquals("q", firstKey(view))

        // Leaving the typing test restores the remembered page (123) in a normal text field.
        service.onFinishInputView(true)
        service.onFinishInput()
        service.onStartInput(normal, false)
        service.onStartInputView(normal, false)
        assertEquals("1", firstKey(view))
    }

    @Test
    fun typingTestStartSetsKeyboardLanguagePreferences() {
        // Spec: K-23
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).create().get()
        val prefs = activity.getSharedPreferences(UsageLogger.PREFS, android.content.Context.MODE_PRIVATE)
        val langGroup = activity.findViewById<android.widget.RadioGroup>(R.id.groupTestLang)
        val btnStart = activity.findViewById<android.widget.Button>(R.id.btnTestStart)
        val btnStop = activity.findViewById<android.widget.Button>(R.id.btnTestStop)

        langGroup.check(R.id.radioTestFr)
        btnStart.performClick()
        assertTrue(prefs.getBoolean(BilingualImeService.KEY_FRENCH, false))
        assertFalse(prefs.getBoolean(BilingualImeService.KEY_AUTO_LANG, false))
        btnStop.performClick()

        langGroup.check(R.id.radioTestBoth)
        btnStart.performClick()
        assertTrue(prefs.getBoolean(BilingualImeService.KEY_AUTO_LANG, false))
        btnStop.performClick()

        langGroup.check(R.id.radioTestEn)
        btnStart.performClick()
        assertFalse(prefs.getBoolean(BilingualImeService.KEY_FRENCH, true))
        assertFalse(prefs.getBoolean(BilingualImeService.KEY_AUTO_LANG, true))
        btnStop.performClick()
    }

    @Test
    fun spaceSlideTowardEndOfTextStillTypesSpace() {
        // Spec: K-11
        val service = createService()
        val view = service.onCreateInputView()
        val editable = Editable.Factory.getInstance().newEditable("home")
        val sentKeys = ArrayList<Int>()
        var nullSurrounding = false
        val ic = object : BaseInputConnection(view, true) {
            override fun getEditable(): Editable = editable
            override fun sendKeyEvent(event: android.view.KeyEvent): Boolean {
                if (event.action == android.view.KeyEvent.ACTION_DOWN) sentKeys += event.keyCode
                return super.sendKeyEvent(event)
            }
            override fun getTextAfterCursor(length: Int, flags: Int): CharSequence? =
                if (nullSurrounding) null else super.getTextAfterCursor(length, flags)
            override fun getTextBeforeCursor(length: Int, flags: Int): CharSequence? =
                if (nullSurrounding) null else super.getTextBeforeCursor(length, flags)
        }
        val textInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            packageName = "com.example"
        }
        val im = service.onCreateInputMethodInterface()
        fun open(info: EditorInfo) {
            im.startInput(ic, info)
            service.onStartInputView(info, false)
        }
        val space = view.findViewById<View>(R.id.btnSpace)
        val density = service.resources.displayMetrics.density
        var now = SystemClock.uptimeMillis()
        fun slideSpace(dxDp: Float) {
            now += 500
            space.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 200f, 20f, 0))
            space.dispatchTouchEvent(MotionEvent.obtain(now, now + 30, MotionEvent.ACTION_MOVE, 200f + dxDp * density, 20f, 0))
            space.dispatchTouchEvent(MotionEvent.obtain(now, now + 60, MotionEvent.ACTION_UP, 200f + dxDp * density, 20f, 0))
        }

        // Sliding right at end of text cannot move the cursor, so release types a space.
        android.text.Selection.setSelection(editable, editable.length)
        open(textInfo)
        slideSpace(40f)
        assertEquals("home ", editable.toString())
        assertTrue(sentKeys.isEmpty())

        // Sliding left from end of text sends DPAD_LEFT and types no space.
        slideSpace(-40f)
        assertEquals("home ", editable.toString())
        assertTrue(android.view.KeyEvent.KEYCODE_DPAD_LEFT in sentKeys)

        // Sliding left at start of text cannot move the cursor, so release types a space.
        sentKeys.clear()
        editable.replace(0, editable.length, "home")
        android.text.Selection.setSelection(editable, 0)
        slideSpace(-40f)
        assertEquals(" home", editable.toString())
        assertTrue(sentKeys.isEmpty())

        // With all text selected, sliding either way sends DPAD instead of replacing the selection with Space.
        sentKeys.clear()
        editable.replace(0, editable.length, "hello world")
        android.text.Selection.setSelection(editable, 0, editable.length)
        slideSpace(40f)
        assertEquals("hello world", editable.toString())
        assertTrue(android.view.KeyEvent.KEYCODE_DPAD_RIGHT in sentKeys)

        // In a TYPE_NULL (terminal-style) field, sliding still sends DPAD even when surrounding text is empty.
        sentKeys.clear()
        editable.clear()
        open(EditorInfo().apply { inputType = InputType.TYPE_NULL; packageName = "com.example" })
        slideSpace(-40f)
        assertEquals("", editable.toString())
        assertTrue(android.view.KeyEvent.KEYCODE_DPAD_LEFT in sentKeys)

        // When an editor returns null for surrounding text, sliding still sends DPAD.
        sentKeys.clear()
        nullSurrounding = true
        open(textInfo)
        slideSpace(40f)
        assertEquals("", editable.toString())
        assertTrue(android.view.KeyEvent.KEYCODE_DPAD_RIGHT in sentKeys)
    }

    @Test
    fun thirdRowExtendsDownwardAboveSpaceWithUniformDrawnKeyHeight() {
        // Spec: K-5, K-3
        val service = createService()
        val view = service.onCreateInputView()
        val editable = Editable.Factory.getInstance().newEditable("")
        val ic = object : BaseInputConnection(view, true) {
            override fun getEditable(): Editable = editable
            override fun getExtractedText(
                request: android.view.inputmethod.ExtractedTextRequest?,
                flags: Int
            ): android.view.inputmethod.ExtractedText = android.view.inputmethod.ExtractedText().apply {
                text = editable.toString()
                selectionStart = android.text.Selection.getSelectionStart(editable)
                selectionEnd = android.text.Selection.getSelectionEnd(editable)
            }
        }
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            packageName = "com.example"
        }
        service.onCreateInputMethodInterface().startInput(ic, info)
        service.onStartInputView(info, false)
        bodyHeight(view)

        val row1 = view.findViewById<ViewGroup>(R.id.row1)
        val row3 = view.findViewById<ViewGroup>(R.id.row3)
        val row4 = view.findViewById<ViewGroup>(R.id.row4)
        // Row 3 absorbs the extra 0.1 row weight below its drawn keys; row 4 matches row 1.
        assertTrue("row3 (${row3.height}) should be taller than row1 (${row1.height})", row3.height > row1.height + 2)
        assertEquals(row1.height.toFloat(), row4.height.toFloat(), 2f)
        val r1Key = row1.getChildAt(0) as KeyButton
        val r3Key = (0 until row3.childCount).map { row3.getChildAt(it) }
            .filterIsInstance<KeyButton>()
            .first { it.text.toString().equals("n", ignoreCase = true) }
        assertEquals(BilingualImeService.KEY_GAP_Y, r1Key.insetBottom)
        assertTrue(
            "row3 key insetBottom (${r3Key.insetBottom}) should include extra bottom reach",
            r3Key.insetBottom > BilingualImeService.KEY_GAP_Y + 2
        )

        // A tap in the extra bottom band of row3 (just above row4/Space) types 'n', not Space.
        val t = SystemClock.uptimeMillis()
        val lowY = r3Key.height - 1f
        r3Key.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, r3Key.width / 2f, lowY, 0))
        r3Key.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, r3Key.width / 2f, lowY, 0))
        assertEquals("n", editable.toString())
    }

    private fun spaceText(view: View): String = view.findViewById<TextView>(R.id.btnSpace).text.toString()

    private fun firstKey(view: View): String {
        var v: View = view.findViewById<ViewGroup>(R.id.row1).getChildAt(0)
        while (v is ViewGroup) v = v.getChildAt(0)
        return (v as TextView).text.toString()
    }
}
