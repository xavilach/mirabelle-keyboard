package com.mirabelle.keyboard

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
}
