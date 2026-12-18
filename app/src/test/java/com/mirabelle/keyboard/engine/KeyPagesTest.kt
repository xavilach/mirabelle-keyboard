package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyPagesTest {

    @Test
    fun symbolsKeySwitchesBetweenLettersAndTheAlternatePages() {
        // Spec: K-5
        assertEquals(KeyPage.SYMBOLS_123, KeyLayouts.toggleAlternate(KeyPage.LETTERS))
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

    @Test
    fun dedicatedKeypadsHaveOnlyTheKeysTheirFieldNeeds() {
        // Spec: K-25
        val digitsOnly = KeyLayouts.keypad(KeypadKind.DIGITS)
        assertEquals(
            listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("⌫", "0", "↵")
            ),
            digitsOnly.rows
        )
        assertEquals(emptyList<String>(), digitsOnly.sideKeys)
        for (row in digitsOnly.rows) assertEquals(listOf(1f, 1f, 1f), KeyLayouts.numberPadWeights(row))

        val signed = KeyLayouts.keypad(KeypadKind.SIGNED)
        assertEquals(listOf("-", "0"), signed.rows.last())
        assertEquals(listOf("⌫", "↵"), signed.sideKeys)
        assertEquals(listOf(1f, 2f), KeyLayouts.numberPadWeights(signed.rows.last()))

        val decimal = KeyLayouts.keypad(KeypadKind.DECIMAL)
        assertEquals(listOf("0", "."), decimal.rows.last())
        assertEquals(listOf("⌫", "↵"), decimal.sideKeys)
        assertEquals(listOf(2f, 1f), KeyLayouts.numberPadWeights(decimal.rows.last()))

        val signedDecimal = KeyLayouts.keypad(KeypadKind.SIGNED_DECIMAL)
        assertEquals(listOf("-", "0", "."), signedDecimal.rows.last())
        assertEquals(listOf("⌫", "↵"), signedDecimal.sideKeys)

        val phone = KeyLayouts.keypad(KeypadKind.PHONE)
        assertEquals(listOf("*", "0", "#"), phone.rows.last())
        assertEquals(listOf("+", "-", "⌫", "↵"), phone.sideKeys)

        val date = KeyLayouts.keypad(KeypadKind.DATE)
        assertEquals(listOf("-", "0", "/"), date.rows.last())
        assertEquals(listOf("⌫", "↵"), date.sideKeys)

        val time = KeyLayouts.keypad(KeypadKind.TIME)
        assertEquals(listOf("0", ":"), time.rows.last())
        assertEquals(listOf("⌫", "↵"), time.sideKeys)
        assertEquals(listOf(2f, 1f), KeyLayouts.numberPadWeights(time.rows.last()))

        val dateTime = KeyLayouts.keypad(KeypadKind.DATETIME)
        assertEquals(listOf("-", "0", "␣"), dateTime.rows.last())
        assertEquals(listOf("/", ":", "⌫", "↵"), dateTime.sideKeys)

        for (kind in KeypadKind.entries) {
            val pad = KeyLayouts.keypad(kind)
            val all = pad.rows.flatten() + pad.sideKeys
            assertEquals(('0'..'9').map { it.toString() }.toSet(), all.filter { it[0].isDigit() }.toSet())
            assertTrue("$kind has letters", all.none { it[0].isLetter() })
            assertTrue("$kind missing backspace/enter", "⌫" in all && "↵" in all)
            assertEquals(listOf("1", "2", "3"), pad.rows[0])
            assertEquals(listOf("4", "5", "6"), pad.rows[1])
            assertEquals(listOf("7", "8", "9"), pad.rows[2])
        }
    }

    @Test
    fun bottomLeftKeyAdaptsOnLettersAndRestoresCommaOnAlternates() {
        // Spec: K-5, K-25
        assertEquals("@", KeyLayouts.bottomLeftKey(KeyPage.LETTERS, "@"))
        assertEquals("/", KeyLayouts.bottomLeftKey(KeyPage.LETTERS, "/"))
        assertEquals(",", KeyLayouts.bottomLeftKey(KeyPage.LETTERS, ","))
        for (alt in listOf(KeyPage.SYMBOLS_123, KeyPage.SYMBOLS_MORE, KeyPage.EMOJI)) {
            assertEquals(",", KeyLayouts.bottomLeftKey(alt, "@"))
            assertEquals(",", KeyLayouts.bottomLeftKey(alt, "/"))
        }
    }
}
