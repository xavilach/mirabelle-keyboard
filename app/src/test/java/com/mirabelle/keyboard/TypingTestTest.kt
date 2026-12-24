package com.mirabelle.keyboard

import com.mirabelle.keyboard.engine.KeyLayouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
        assertEquals(listOf("en", "fr", "both"), TypingTest.SentenceSet.entries.map { it.code })
        assertEquals(false to false, TypingTest.SentenceSet.EN.keyboardLanguage)
        assertEquals(true to false, TypingTest.SentenceSet.FR.keyboardLanguage)
        assertEquals(false to true, TypingTest.SentenceSet.BOTH.keyboardLanguage)
    }

    @Test
    fun eachSetHasDiverseUniqueTypeableSentences() {
        // Spec: K-23
        assertEquals(TypingTest.EN_SENTENCES, TypingTest.SentenceSet.EN.sentences)
        assertEquals(TypingTest.FR_SENTENCES, TypingTest.SentenceSet.FR.sentences)
        assertEquals(TypingTest.BOTH_SENTENCES, TypingTest.SentenceSet.BOTH.sentences)
        val typeable = buildSet {
            add(' ')
            add(',')
            add('.')
            for (c in 'a'..'z') {
                add(c)
                add(c.uppercaseChar())
            }
            for (accents in KeyLayouts.ACCENTS_FR.values) {
                for (c in accents) {
                    add(c)
                    add(c.uppercaseChar())
                }
            }
            for (row in KeyLayouts.SYMBOLS_123 + KeyLayouts.SYMBOLS_MORE) {
                for (key in row) {
                    if (key != "⇧" && key != "⌫" && key.length == 1) add(key[0])
                }
            }
        }
        for (set in TypingTest.SentenceSet.entries) {
            assertTrue("${set.name} has too few sentences: ${set.sentences.size}", set.sentences.size >= 30)
            assertEquals("${set.name} has duplicates", set.sentences.size, set.sentences.toSet().size)
            for (sentence in set.sentences) {
                assertTrue(sentence.isNotBlank())
                assertEquals("leading/trailing space in: $sentence", sentence.trim(), sentence)
                val bad = sentence.filter { it !in typeable }
                assertTrue("untypeable chars '$bad' in: $sentence", bad.isEmpty())
            }
        }
    }

    @Test
    fun frenchSetCoversAccentsLigaturesAndPunctuation() {
        // Spec: K-23
        val all = TypingTest.FR_SENTENCES.joinToString(" ")
        for (ch in listOf('à', 'â', 'é', 'è', 'ê', 'ë', 'î', 'ï', 'ô', 'œ', 'ù', 'û', 'ç', '«', '»', '?', '!', ':', ';')) {
            assertTrue("missing '$ch' in FR_SENTENCES", ch in all)
        }
    }

    @Test
    fun matchingNormalizesNoBreakSpacesAndCurlyApostrophesOnly() {
        // Spec: K-23
        assertTrue(TypingTest.isComplete("Bonjour !", "Bonjour !"))
        assertTrue(TypingTest.isComplete("Bonjour\u202F!", "Bonjour !"))
        assertTrue(TypingTest.isComplete("Bonjour\u00A0! ", "Bonjour !"))
        assertTrue(TypingTest.isComplete("  C’est prêt. ", "C'est prêt."))
        assertTrue(TypingTest.isComplete("Il a dit\u00A0: «\u00A0Salut\u202F!\u00A0»", "Il a dit : « Salut ! »"))
        assertFalse(TypingTest.isComplete("bonjour !", "Bonjour !"))
        assertFalse(TypingTest.isComplete("C'est pret.", "C'est prêt."))
        assertFalse(TypingTest.isComplete("Bonjour", "Bonjour !"))
        assertFalse(TypingTest.isComplete("Bonjour !!", "Bonjour !"))
    }

    @Test
    fun evaluateReportsPrefixMismatchAndExtraCharacters() {
        // Spec: K-23
        val partial = TypingTest.evaluate("Bonj", "Bonjour")
        assertEquals(TypingTest.Match(matchedPrefix = 4, hasMismatch = false, extraChars = 0, complete = false), partial)

        val typo = TypingTest.evaluate("Bonjoru", "Bonjour")
        assertEquals(TypingTest.Match(matchedPrefix = 5, hasMismatch = true, extraChars = 0, complete = false), typo)

        val extra = TypingTest.evaluate("Bonjour!!", "Bonjour")
        assertEquals(TypingTest.Match(matchedPrefix = 7, hasMismatch = true, extraChars = 2, complete = false), extra)

        val done = TypingTest.evaluate("Bonjour ", "Bonjour")
        assertEquals(TypingTest.Match(matchedPrefix = 7, hasMismatch = false, extraChars = 0, complete = true), done)
    }

    @Test
    fun deckDoesNotRepeatUntilExhaustedOrAcrossReshuffle() {
        // Spec: K-23
        val items = listOf("a", "b", "c")
        val deck = TypingTest.Deck(items) { it }
        val firstRound = listOf(deck.next(), deck.next(), deck.next())
        assertEquals(items.toSet(), firstRound.toSet())
        val firstOfSecond = deck.next()
        assertNotEquals(firstRound.last(), firstOfSecond)
    }

    @Test
    fun gameAdvancesOnlyOnMatchAndExcludesPausedTime() {
        // Spec: K-23
        val game = TypingTest.GameState { it }
        assertEquals(TypingTest.State.IDLE, game.state)
        assertTrue(game.setLanguage(TypingTest.SentenceSet.FR))
        assertEquals(TypingTest.SentenceSet.FR, game.set)

        val first = game.start(nowMs = 1_000L)
        assertEquals(TypingTest.State.RUNNING, game.state)
        assertEquals(TypingTest.FR_SENTENCES[0], first)
        assertFalse(game.setLanguage(TypingTest.SentenceSet.EN))

        // Partial and wrong typing never advances.
        assertNull(game.onTyped(first.dropLast(1), nowMs = 3_000L))
        assertNull(game.onTyped(first + "x", nowMs = 4_000L))
        assertEquals(first, game.currentTarget)
        assertEquals(0, game.completed)

        // Pause excludes the 10-second gap and ignores typing while paused.
        assertTrue(game.pause(nowMs = 6_000L))
        assertEquals(TypingTest.State.PAUSED, game.state)
        assertNull(game.onTyped(first, nowMs = 10_000L))
        assertEquals(5_000L, game.activeSessionMs(nowMs = 16_000L))
        assertTrue(game.resume(nowMs = 16_000L))

        // Exact match advances to the next sentence with 10s active elapsed (5s + 5s).
        val done = game.onTyped(first, nowMs = 21_000L)
        assertNotNull(done)
        assertEquals(first, done!!.finishedTarget)
        assertEquals(10_000L, done.elapsedMs)
        assertEquals(TypingTest.FR_SENTENCES[1], done.nextTarget)
        assertEquals(1, game.completed)

        val summary = game.stop(nowMs = 25_000L)
        assertEquals(TypingTest.Summary(completed = 1, totalChars = first.length, elapsedMs = 14_000L), summary)
        assertEquals(TypingTest.State.IDLE, game.state)
        assertNull(game.stop(nowMs = 30_000L))
    }

    @Test
    fun durationFormatsMinutesAndSeconds() {
        // Spec: K-23
        assertEquals("0:00", TypingTest.formatDuration(0L))
        assertEquals("0:09", TypingTest.formatDuration(9_500L))
        assertEquals("1:05", TypingTest.formatDuration(65_000L))
    }
}
