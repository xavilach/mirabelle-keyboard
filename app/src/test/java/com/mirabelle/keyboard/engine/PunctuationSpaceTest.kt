package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PunctuationSpaceTest {

    @Test
    fun englishTakesTheSpaceBeforeEveryMark() {
        // Spec: W-12
        for (p in listOf(".", ",", ")", "…", "?", "!", ":", ";")) {
            assertTrue(p, PunctuationSpace.takesSpace(p, french = false))
        }
    }

    @Test
    fun frenchKeepsTheSpaceBeforeDoubleMarks() {
        // Spec: W-12
        for (p in listOf("?", "!", ":", ";")) assertFalse(p, PunctuationSpace.takesSpace(p, french = true))
        for (p in listOf(".", ",", ")", "…")) assertTrue(p, PunctuationSpace.takesSpace(p, french = true))
    }

    @Test
    fun otherKeysNeverTakeTheSpace() {
        // Spec: W-12
        for (p in listOf("'", "\"", "(", "-", "@")) {
            assertFalse(p, PunctuationSpace.takesSpace(p, french = false))
            assertFalse(p, PunctuationSpace.takesSpace(p, french = true))
        }
    }

    @Test
    fun bothLanguagesFollowTheLastWord() {
        // Spec: W-20
        assertTrue(PunctuationSpace.french(auto = true, keyboardFrench = false, lastWordFrench = true))
        assertFalse(PunctuationSpace.french(auto = true, keyboardFrench = true, lastWordFrench = false))
    }

    @Test
    fun oneLanguageFollowsTheKeyboard() {
        // Spec: W-20
        assertTrue(PunctuationSpace.french(auto = false, keyboardFrench = true, lastWordFrench = false))
        assertFalse(PunctuationSpace.french(auto = false, keyboardFrench = false, lastWordFrench = true))
    }

    private val narrow = PunctuationSpace.NARROW_NBSP.toString()
    private val nbsp = PunctuationSpace.NBSP.toString()

    @Test
    fun frenchSpaceTypedBySpaceBecomesNoBreak() {
        // Spec: W-21
        for (p in listOf("?", "!", ";", "»")) {
            assertEquals(p, PunctuationSpace.Before(1, narrow), PunctuationSpace.before(p, true, true, ' '))
        }
        assertEquals(PunctuationSpace.Before(1, nbsp), PunctuationSpace.before(":", true, true, ' '))
        // A space typed earlier, not by the last Space, is the space before the mark too.
        assertEquals(PunctuationSpace.Before(1, narrow), PunctuationSpace.before("?", true, false, ' '))
    }

    @Test
    fun frenchMarkRightAfterAWordGetsItsSpace() {
        // Spec: W-21
        for (p in listOf("?", "!", ";", "»")) {
            assertEquals(p, PunctuationSpace.Before(0, narrow), PunctuationSpace.before(p, true, false, 'z'))
        }
        assertEquals(PunctuationSpace.Before(0, nbsp), PunctuationSpace.before(":", true, false, 'é'))
        assertEquals(PunctuationSpace.Before(0, narrow), PunctuationSpace.before("?", true, false, ')'))
        assertEquals(PunctuationSpace.Before(0, narrow), PunctuationSpace.before("!", true, false, '»'))
        assertEquals(PunctuationSpace.Before(0, narrow), PunctuationSpace.before("»", true, false, '!'))
    }

    @Test
    fun frenchAddsNoSecondSpace() {
        // Spec: W-21
        for (prev in listOf(PunctuationSpace.NBSP, PunctuationSpace.NARROW_NBSP, null)) {
            for (p in listOf("?", "!", ":", ";", "»")) {
                assertEquals(PunctuationSpace.Before.NONE, PunctuationSpace.before(p, true, false, prev))
            }
        }
        // "?!", a time "10:30", a new line, a mark after "«": nothing is added.
        assertEquals(PunctuationSpace.Before.NONE, PunctuationSpace.before("!", true, false, '?'))
        assertEquals(PunctuationSpace.Before.NONE, PunctuationSpace.before(":", true, false, '1'))
        assertEquals(PunctuationSpace.Before.NONE, PunctuationSpace.before("?", true, false, '\n'))
        assertEquals(PunctuationSpace.Before.NONE, PunctuationSpace.before("»", true, false, '«'))
        assertEquals(PunctuationSpace.Before.NONE, PunctuationSpace.before("»", true, false, '\n'))
    }

    @Test
    fun frenchStillTakesTheSpaceBeforePeriodAndComma() {
        // Spec: W-21
        assertEquals(PunctuationSpace.Before(1, ""), PunctuationSpace.before(".", true, true, ' '))
        assertEquals(PunctuationSpace.Before.NONE, PunctuationSpace.before(",", true, false, ' '))
        assertEquals(PunctuationSpace.Before.NONE, PunctuationSpace.before(".", true, false, 'z'))
    }

    @Test
    fun englishOnlyTakesTheSpaceSpaceTyped() {
        // Spec: W-21
        for (p in listOf("?", "!", ":", ";", ".")) {
            assertEquals(PunctuationSpace.Before(1, ""), PunctuationSpace.before(p, false, true, ' '))
            assertEquals(PunctuationSpace.Before.NONE, PunctuationSpace.before(p, false, false, ' '))
            assertEquals(PunctuationSpace.Before.NONE, PunctuationSpace.before(p, false, false, 'z'))
        }
        assertEquals(PunctuationSpace.Before.NONE, PunctuationSpace.before("»", false, true, ' '))
        assertEquals(PunctuationSpace.Before.NONE, PunctuationSpace.before("»", false, false, 'z'))
    }

    @Test
    fun frenchOpeningQuoteBringsItsSpace() {
        // Spec: W-21
        assertEquals("«$nbsp", PunctuationSpace.text("«", french = true))
        assertEquals("«", PunctuationSpace.text("«", french = false))
        assertEquals("»", PunctuationSpace.text("»", french = true))
        assertEquals("?", PunctuationSpace.text("?", french = true))
    }
}
