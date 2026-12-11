package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanguageRowTest {
    @Test
    fun theOrderIsAlwaysTheSame() {
        // Spec: K-1
        assertEquals(listOf("EN", "FR", "EN+FR"), LanguageRow.items)
        assertEquals(0, LanguageRow.anchor(Language.EN))
        assertEquals(1, LanguageRow.anchor(Language.FR))
        assertEquals(2, LanguageRow.anchor(Language.BOTH))
    }

    private fun row(current: Language, cx: Float) =
        AccentRow(LanguageRow.items, cx, keyTop = 200f, cell = 60f, height = 50f, width = 400f, anchor = LanguageRow.anchor(current))

    @Test
    fun theLanguageInUseIsUnderTheFingerWhenTheRowFits() {
        // Spec: K-1
        val r = row(Language.FR, cx = 200f)
        assertEquals(listOf("EN", "FR", "EN+FR"), r.labels)
        assertEquals(110f, r.left, 0.01f)
        assertEquals(1, r.highlighted)
        assertNull(r.release())
        r.move(250f, 220f)
        assertEquals("EN+FR", r.release())
    }

    @Test
    fun atTheRightEdgeTheHighlightWaitsForTheFingerToMove() {
        // Spec: K-1
        // Enter is at the right edge: the row ends there, EN highlighted though the finger is on EN+FR.
        val r = row(Language.EN, cx = 370f)
        assertEquals(220f, r.left, 0.01f)
        assertEquals(0, r.highlighted)
        r.move(375f, 220f)
        assertEquals(0, r.highlighted)
        assertNull(r.release())
        r.move(310f, 220f)
        assertEquals("FR", r.release())
        r.move(370f, 220f)
        assertEquals("EN+FR", r.release())
        r.move(370f, 0f)
        assertNull(r.release())
    }

    @Test
    fun aCellNamesItsLanguage() {
        // Spec: K-1
        assertEquals(Language.EN, LanguageRow.picked("EN"))
        assertEquals(Language.FR, LanguageRow.picked("FR"))
        assertEquals(Language.BOTH, LanguageRow.picked("EN+FR"))
        assertNull(LanguageRow.picked(null))
        assertNull(LanguageRow.picked("DE"))
    }

    @Test
    fun theStoredSwitchesGiveTheLanguage() {
        // Spec: K-1, K-16
        assertEquals(Language.EN, Language.of(french = false, auto = false))
        assertEquals(Language.FR, Language.of(french = true, auto = false))
        assertEquals(Language.BOTH, Language.of(french = true, auto = true))
        assertEquals(Language.BOTH, Language.of(french = false, auto = true))
    }
}
