package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutPagesTest {

    @Test
    fun frenchAccentsAreTheFrenchLettersOnly() {
        // Spec: K-6
        val all = KeyLayouts.ACCENTS_FR.values.joinToString("").toSet()
        assertEquals("àâéèêëîïôœùûç".toSet(), all)
        assertEquals(setOf('a', 'e', 'i', 'o', 'u', 'c'), KeyLayouts.ACCENTS_FR.keys)
        assertEquals("éèêë", KeyLayouts.ACCENTS_FR['e'])
    }

    @Test
    fun alternatePagesAreDistinctAndFullSize() {
        // Spec: K-5, K-8
        val pages = listOf(KeyLayouts.SYMBOLS_123, KeyLayouts.SYMBOLS_MORE, KeyLayouts.EMOJI)
        for (p in pages) {
            assertEquals(listOf(10, 10, 9), p.map { it.size })
            assertEquals("⌫", p.last().last())
        }
        assertEquals("0123456789".toSet(), KeyLayouts.SYMBOLS_123.first().map { it.single() }.toSet())
        assertEquals(KeyLayouts.NUMBER_ROW, KeyLayouts.SYMBOLS_123.first())
        assertTrue("€" in KeyLayouts.SYMBOLS_MORE.flatten())
        assertEquals(KeyLayouts.SYMBOLS_MORE, KeyLayouts.symbolRows(KeyPage.SYMBOLS_MORE))
        assertEquals(KeyLayouts.EMOJI, KeyLayouts.symbolRows(KeyPage.EMOJI))
        assertEquals(KeyLayouts.SYMBOLS_123, KeyLayouts.symbolRows(KeyPage.SYMBOLS_123))
    }

    @Test
    fun frenchQuotesAreOnTheSymbolPage() {
        // Spec: W-21
        val keys = KeyLayouts.SYMBOLS_MORE.flatten()
        assertTrue("«" in keys && "»" in keys)
        assertEquals(keys.indexOf("«") + 1, keys.indexOf("»"))
    }

    @Test
    fun letterLayoutsHaveNoDigits() {
        // Spec: K-5
        for (layout in listOf(KeyLayouts.QWERTY, KeyLayouts.AZERTY)) {
            assertTrue(layout.flatten().none { it.any(Char::isDigit) })
            assertEquals("⇧", layout.last().first())
            assertEquals("⌫", layout.last().last())
        }
        assertEquals("abc", KeyLayouts.pageName(KeyPage.LETTERS))
    }

    @Test
    fun eachLanguageHasItsOwnLayout() {
        // Spec: K-19, K-1
        assertEquals(KeyLayouts.QWERTY, KeyLayouts.letters(LetterLayout.QWERTY))
        assertEquals(KeyLayouts.AZERTY, KeyLayouts.letters(LetterLayout.AZERTY))
        assertEquals(KeyLayouts.BEPO, KeyLayouts.letters(LetterLayout.BEPO))
        assertEquals(LetterLayout.QWERTY, KeyLayouts.defaultLayout(french = false))
        assertEquals(LetterLayout.AZERTY, KeyLayouts.defaultLayout(french = true))
        assertEquals(LetterLayout.BEPO, KeyLayouts.layoutNamed("BEPO", french = false))
        assertEquals(LetterLayout.QWERTY, KeyLayouts.layoutNamed("QWERTY", french = true))
        assertEquals(LetterLayout.QWERTY, KeyLayouts.layoutNamed(null, french = false))
        assertEquals(LetterLayout.AZERTY, KeyLayouts.layoutNamed(null, french = true))
        assertEquals(LetterLayout.AZERTY, KeyLayouts.layoutNamed("DVORAK", french = true))
    }
}
