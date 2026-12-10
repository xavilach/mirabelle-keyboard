package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyPagesTest {

    @Test
    fun symbolsKeyCyclesLettersNumbersSymbolsEmoji() {
        // Spec: K-5
        var page = KeyPage.LETTERS
        val seen = ArrayList<KeyPage>()
        repeat(4) {
            page = KeyLayouts.nextPage(page)
            seen += page
        }
        assertEquals(listOf(KeyPage.SYMBOLS_123, KeyPage.SYMBOLS_MORE, KeyPage.EMOJI, KeyPage.LETTERS), seen)
    }

    @Test
    fun emojiPageHasTheCommonFacesAndBackspace() {
        // Spec: K-8
        val keys = KeyLayouts.EMOJI.flatten()
        for (face in listOf(":)", ";)", ":D", ":(", ":P", ":/", ":O", "<3", "xD", "^^")) {
            assertTrue("$face missing", face in keys)
        }
        assertTrue("😂" in keys)
        assertEquals("⌫", KeyLayouts.EMOJI.last().last())
        assertEquals(KeyLayouts.SYMBOLS_123.map { it.size }, KeyLayouts.EMOJI.map { it.size })
    }

    @Test
    fun everyPageHasRows() {
        // Spec: K-5, K-8
        for (page in KeyPage.values()) {
            val rows = KeyLayouts.symbolRows(page)
            if (page == KeyPage.LETTERS) assertTrue(rows.isEmpty()) else assertEquals(3, rows.size)
        }
    }
}
