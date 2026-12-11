package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanguageRowTest {
    @Test
    fun theLanguageInUseComesFirstThenTheOthers() {
        // Spec: K-1
        assertEquals(listOf("EN", "FR", "EN+FR"), LanguageRow.items(Language.EN))
        assertEquals(listOf("FR", "EN", "EN+FR"), LanguageRow.items(Language.FR))
        assertEquals(listOf("EN+FR", "EN", "FR"), LanguageRow.items(Language.BOTH))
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
