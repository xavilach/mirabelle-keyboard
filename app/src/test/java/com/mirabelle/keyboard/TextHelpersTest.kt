package com.mirabelle.keyboard

import com.mirabelle.keyboard.engine.DeterministicPredictor
import com.mirabelle.keyboard.engine.KeyLayouts
import com.mirabelle.keyboard.engine.PersonalWords
import com.mirabelle.keyboard.engine.WordEntry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
