package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyPagesTest {

    @Test
    fun symbolsKeySwitchesBetweenLettersAndTheAlternatePages() {
        // Spec: K-5
        assertEquals(KeyPage.SYMBOLS_123, KeyLayouts.toggleAlternate(KeyPage.LETTERS))
        for (page in KeyPage.entries) {
            assertEquals(KeyPage.SYMBOLS_123, KeyLayouts.pageForField(numeric = true, textPage = page))
            assertEquals(page, KeyLayouts.pageForField(numeric = false, textPage = page))
        }
        for (page in listOf(KeyPage.SYMBOLS_123, KeyPage.SYMBOLS_MORE, KeyPage.EMOJI)) {
            assertEquals(KeyPage.LETTERS, KeyLayouts.toggleAlternate(page))
        }
    }

    @Test
    fun shiftCyclesTheAlternatePages() {
        // Spec: K-5
        var page = KeyPage.SYMBOLS_123
        val seen = ArrayList<KeyPage>()
        repeat(3) {
            page = KeyLayouts.nextAlternate(page)
            seen += page
        }
        assertEquals(listOf(KeyPage.SYMBOLS_MORE, KeyPage.EMOJI, KeyPage.SYMBOLS_123), seen)
        assertEquals(KeyPage.LETTERS, KeyLayouts.nextAlternate(KeyPage.LETTERS))
    }

    @Test
    fun alternatePagesHaveShiftWhereTheLettersHaveIt() {
        // Spec: K-5
        for (page in listOf(KeyPage.SYMBOLS_123, KeyPage.SYMBOLS_MORE, KeyPage.EMOJI)) {
            assertEquals("⇧", KeyLayouts.symbolRows(page).last().first())
        }
        assertEquals("#+=", KeyLayouts.pageName(KeyLayouts.nextAlternate(KeyPage.SYMBOLS_123)))
        assertEquals("☺", KeyLayouts.pageName(KeyPage.EMOJI))
        assertEquals("123", KeyLayouts.pageName(KeyPage.SYMBOLS_123))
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
