package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContextAccentsTest {

    private val words = setOf(
        "dormir", "faire", "manger", "côté", "voir", "prendre", "pain", "frère", "hier", "maison"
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
}
