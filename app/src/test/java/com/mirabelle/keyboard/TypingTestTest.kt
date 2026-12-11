package com.mirabelle.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypingTestTest {
    @Test
    fun theButtonCyclesEnglishFrenchAndBoth() {
        // Spec: K-23
        assertEquals(TypingTest.SentenceSet.FR, TypingTest.SentenceSet.EN.next())
        assertEquals(TypingTest.SentenceSet.BOTH, TypingTest.SentenceSet.FR.next())
        assertEquals(TypingTest.SentenceSet.EN, TypingTest.SentenceSet.BOTH.next())
        assertEquals(listOf("English", "Français", "EN+FR"), TypingTest.SentenceSet.entries.map { it.label })
    }

    @Test
    fun eachSetHasItsOwnSentences() {
        // Spec: K-23
        assertEquals(TypingTest.EN_SENTENCES, TypingTest.SentenceSet.EN.sentences)
        assertEquals(TypingTest.FR_SENTENCES, TypingTest.SentenceSet.FR.sentences)
        assertEquals(TypingTest.BOTH_SENTENCES, TypingTest.SentenceSet.BOTH.sentences)
        for (set in TypingTest.SentenceSet.entries) {
            assertTrue(set.sentences.size >= 10)
            assertEquals(set.sentences.size, set.sentences.toSet().size)
        }
    }
}
