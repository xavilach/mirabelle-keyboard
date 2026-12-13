package com.mirabelle.keyboard.engine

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
}
