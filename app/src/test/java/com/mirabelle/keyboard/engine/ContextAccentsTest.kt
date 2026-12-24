package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextAccentsTest {

    private val words = setOf(
        "dormir", "faire", "manger", "mangé", "côté", "voir", "prendre", "pain", "frère", "hier", "maison",
        "encore", "sucre", "caractère", "poivre", "pouvoir", "théâtre", "derrière", "octobre", "papier",
        "officier", "officié", "savoir", "dîner", "dîné", "plusieurs", "peu", "moins"
    )
    private val isWord: (String) -> Boolean = { it in words }

    private fun fix(before: String, typed: String) = ContextAccents.pairFix(before, typed, isWord)

    @Test
    fun aBeforeSetPhraseOrInfinitiveBecomesAccented() {
        // Spec: W-6
        assertEquals(ContextAccents.Fix("a ", "à "), fix("dormir a ", "côté"))
        assertEquals(ContextAccents.Fix("a ", "à "), fix("des choses a ", "faire"))
        assertEquals(ContextAccents.Fix("A ", "À "), fix("A ", "côté"))
    }

    @Test
    fun aAfterSubjectIsTheVerb() {
        // Spec: W-6
        assertNull(fix("il a ", "faire"))
        assertNull(fix("qu'elle a ", "manger"))
    }

    @Test
    fun aBeforeOrdinaryNounIsLeftAlone() {
        // Spec: W-6
        assertNull(fix("Paul a ", "maison"))
        assertNull(fix("Paul a ", "la"))
        assertNull(fix("a ", "frère"))
        assertNull(fix("a ", "hier"))
    }

    @Test
    fun duAfterAvoirBeforeInfinitiveBecomesDu() {
        // Spec: W-6
        assertEquals(ContextAccents.Fix("du ", "dû "), fix("j'ai du ", "dormir"))
        assertEquals(ContextAccents.Fix("du ", "dû "), fix("il aurait du ", "prendre"))
        assertEquals(ContextAccents.Fix("DU ", "DÛ "), fix("J'AI DU ", "DORMIR"))
    }

    @Test
    fun partitiveDuIsLeftAlone() {
        // Spec: W-6
        assertNull(fix("j'ai du ", "pain"))
        assertNull(fix("je mange du ", "dormir"))
    }

    @Test
    fun needsExactlyOneSpaceBeforeTheWord() {
        // Spec: W-6
        assertNull(fix("dormir a", "côté"))
        assertNull(fix("dormir a  ", "côté"))
    }

    @Test
    fun ouOfPlaceBecomesOu() {
        // Spec: W-6
        assertEquals(ContextAccents.Fix("ou ", "où "), fix("là ou ", "tu"))
        assertEquals(ContextAccents.Fix("ou ", "où "), fix("n'importe ou ", "dans"))
        assertEquals(ContextAccents.Fix("d'ou ", "d'où "), fix("d'ou ", "vient"))
        assertEquals(ContextAccents.Fix("D'ou ", "D'où "), fix("D'ou ", "vient"))
        assertEquals(ContextAccents.Fix("d’ou ", "d’où "), fix("d’ou ", "vient"))
        assertEquals(ContextAccents.Fix("A ", "À "), fix("Bonjour.\nA ", "faire"))
        assertNull(fix("Bonjour\nil a ", "faire"))
    }

    @Test
    fun ouAsOrIsLeftAlone() {
        // Spec: W-6
        assertNull(fix("du pain ou ", "du"))
        assertNull(fix("ou ", "bien"))
    }

    @Test
    fun surMeaningSureBecomesSur() {
        // Spec: W-6
        assertEquals(ContextAccents.Fix("sur ", "sûr "), fix("bien sur ", "que"))
        assertEquals(ContextAccents.Fix("sur ", "sûr "), fix("je suis sur ", "que"))
        assertEquals(ContextAccents.Fix("sur ", "sûr "), fix("pas sur ", "qu'il"))
        assertEquals(ContextAccents.Fix("sur ", "sûr "), fix("c'est sur ", "de"))
    }

    @Test
    fun surAsOnIsLeftAlone() {
        // Spec: W-6
        assertNull(fix("bien sur ", "la"))
        assertNull(fix("c'est sur ", "la"))
        assertNull(fix("posé sur ", "que"))
    }

    @Test
    fun nounsAndAdverbsWithAVerbEndingAreNotInfinitives() {
        // Spec: W-6
        for (w in listOf("encore", "sucre", "caractère", "poivre", "pouvoir", "théâtre", "derrière", "octobre", "papier", "officier")) {
            assertFalse(w, ContextAccents.isInfinitive(w, isWord))
            assertNull(w, fix("Paul a ", w))
            assertNull(w, fix("j'ai du ", w))
        }
        for (w in listOf("dormir", "faire", "manger", "voir", "prendre", "être", "avoir", "résoudre")) {
            assertTrue(w, ContextAccents.isInfinitive(w, isWord))
        }
        assertFalse(ContextAccents.isInfinitive("er", { true }))
        assertFalse(ContextAccents.isInfinitive("fer", { true }))
        assertFalse(ContextAccents.isInfinitive("zorker", { it == "zorké" }))
    }

    @Test
    fun anInfinitiveThatIsANounStaysOneAfterDu() {
        // Spec: W-6
        assertNull(fix("il y a du ", "savoir"))
        assertNull(fix("j'ai du ", "dîner"))
        assertEquals(ContextAccents.Fix("a ", "à "), fix("reste a ", "savoir"))
    }

    @Test
    fun wordsThatFollowTheVerbTooNeedTheStartOfAClause() {
        // Spec: W-6
        for (w in listOf("plusieurs", "peu", "moins", "jamais", "chaque", "chacun", "quel", "quelle", "quels", "quelles")) {
            assertNull(w, fix("Marie a ", w))
            assertEquals(w, ContextAccents.Fix("A ", "À "), fix("A ", w))
            assertEquals(w, ContextAccents.Fix("a ", "à "), fix("Bonjour, a ", w))
        }
        assertEquals(ContextAccents.Fix("A ", "À "), fix("Il est tard. A ", "quelle"))
    }

    @Test
    fun aAfterAPronounIsTheVerb() {
        // Spec: W-6
        for (pronoun in listOf("nous", "vous", "lui", "leur")) assertNull(pronoun, fix("il $pronoun a ", "demain"))
    }

    @Test
    fun partoutOuPresqueIsLeftAlone() {
        // Spec: W-6
        assertNull(fix("partout ou ", "presque"))
        assertEquals(ContextAccents.Fix("ou ", "où "), fix("partout ou ", "tu"))
        assertEquals(ContextAccents.Fix("ou ", "où "), fix("là ou ", "presque"))
    }
}
