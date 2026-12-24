package com.mirabelle.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.mirabelle.keyboard.engine.DeterministicPredictor
import com.mirabelle.keyboard.engine.KeyLayouts
import com.mirabelle.keyboard.engine.PersonalWords
import com.mirabelle.keyboard.engine.WordEntry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TextHelpersTest {

    @Test
    fun findsWordBeforeAndAroundCursorAndTrimsSelection() {
        // Spec: W-7
        assertEquals("hello", TextHelpers.wordBeforeCursor("say hello", "", 9))
        assertEquals("hello", TextHelpers.wordBeforeCursor("say ’hello", "", 10))
        assertNull(TextHelpers.wordBeforeCursor("say hel", "lo", 7))
        assertNull(TextHelpers.wordBeforeCursor("say hello ", "", 10))
        assertEquals("hello-", TextHelpers.wordBeforeCursor("say hello-", "", 10))
        assertNull(TextHelpers.wordBeforeCursor("hello", "", 2))

        assertEquals("hello" to (4..8), TextHelpers.wordAroundCursor("say hel", "lo!", 7))
        assertEquals("l'école" to (0..6), TextHelpers.wordAroundCursor("l'éc", "ole", 4))
        assertNull(TextHelpers.wordAroundCursor("say ", "hello", 4))

        assertEquals("hello" to null, TextHelpers.trimSelectedWord("hello", 0, 5))
        assertEquals("hello" to (5..9), TextHelpers.trimSelectedWord(" (hello) ", 3, 12))
        assertNull(TextHelpers.trimSelectedWord("hello ", -1, -1))
        assertNull(TextHelpers.trimSelectedWord("two words", 0, 9))
    }

    @Test
    fun findsWordStartsAndRedactsEmojiSurrogates() {
        // Spec: K-11, P-2
        assertArrayEquals(intArrayOf(2, 5, 7), TextHelpers.wordStartsBefore("a bc d "))
        assertArrayEquals(intArrayOf(), TextHelpers.wordStartsBefore("   "))
        assertEquals("abc", TextHelpers.redactSurrogates("abc"))
        assertEquals("", TextHelpers.redactSurrogates("hi 😂"))
    }

    @Test
    fun enterShowsTheActionItDoes() {
        // Spec: K-13
        fun info(options: Int, type: Int = InputType.TYPE_CLASS_TEXT) = EditorInfo().apply {
            imeOptions = options
            inputType = type
        }
        val multiLine = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        val send = info(EditorInfo.IME_ACTION_SEND, multiLine)
        assertEquals(EditorInfo.IME_ACTION_SEND, TextHelpers.enterAction(send))
        assertEquals("Send", TextHelpers.enterLabel(send, isFrench = false))
        assertEquals("Envoyer", TextHelpers.enterLabel(send, isFrench = true))
        val newLine = info(EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION, multiLine)
        val none = listOf(newLine, info(EditorInfo.IME_ACTION_NONE), info(EditorInfo.IME_ACTION_UNSPECIFIED), null)
        for (i in none) {
            assertNull(TextHelpers.enterAction(i))
            assertEquals("↵", TextHelpers.enterLabel(i, isFrench = false))
        }
        for (action in EditorInfo.IME_ACTION_GO..EditorInfo.IME_ACTION_PREVIOUS) {
            assertEquals(action, TextHelpers.enterAction(info(action)))
            assertNotEquals("↵", TextHelpers.enterLabel(info(action), isFrench = false))
        }
    }

    @Test
    fun onlyAnAllCapitalsTextFieldWantsAllCaps() {
        // Spec: K-12
        fun wants(type: Int) = TextHelpers.wantsAllCaps(EditorInfo().apply { inputType = type })
        assertTrue(wants(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS))
        assertFalse(wants(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES))
        assertFalse(wants(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS))
        assertFalse(TextHelpers.wantsAllCaps(null))
    }

    @Test
    fun letterProbabilitiesFallBackToSegmentAfterHyphen() {
        // Spec: K-7, W-2
        val p = DeterministicPredictor().apply {
            loadDictionary(
                listOf(
                    WordEntry("fast", 6000),
                    WordEntry("track", 6000),
                    WordEntry("école", 6000)
                )
            )
        }
        assertEquals(emptyMap<Char, Double>(), TextHelpers.letterProbabilities("fast-", false, p))
        assertEquals(1.0, TextHelpers.letterProbabilities("fast-tr", false, p).getValue('a'), 1e-9)
        assertEquals(1.0, TextHelpers.letterProbabilities("fast-l'ec", true, p).getValue('o'), 1e-9)
    }

    @Test
    fun nextLettersFollowTheStemAfterAnElision() {
        // Spec: K-7, W-2
        val p = DeterministicPredictor().apply { loadDictionary(listOf(WordEntry("elle", 6000))) }
        for (elision in PersonalWords.ELISIONS) {
            assertEquals(elision, setOf('l'), TextHelpers.letterProbabilities("$elision'e", french = true, predictor = p).keys)
        }
        assertEquals(setOf('l'), TextHelpers.letterProbabilities("Quoiqu’e", french = true, predictor = p).keys)
        assertEquals(emptySet<Char>(), TextHelpers.letterProbabilities("quoiqu'e", french = false, predictor = p).keys)
    }

    @Test
    fun redactsEveryEmojiPageKeyAndEachPartOfAnEmoji() {
        // Spec: K-8, P-2
        assertEquals("", TextHelpers.redactSurrogates("❤️"))
        assertEquals("", TextHelpers.redactSurrogates("✨"))
        assertEquals("", TextHelpers.redactSurrogates("ok ✨"))
        for (key in KeyLayouts.EMOJI.flatten() - setOf("⇧", "⌫")) assertEquals(key, "", TextHelpers.redactSurrogates(key))
        // Backspace logs one char: the last of "❤️" is the variation selector.
        for (part in listOf("❤", "\uFE0F", "\u200D")) assertEquals("", TextHelpers.redactSurrogates(part))
        for (text in listOf("", "é", "'", "l'été", "(ok)", "10 €", "3 < 4")) {
            assertEquals(text, TextHelpers.redactSurrogates(text))
        }
    }
}
