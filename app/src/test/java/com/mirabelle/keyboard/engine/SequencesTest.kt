package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SequencesTest {

    @Test
    fun twoItemsInARowGiveTheNext() {
        // Spec: N-4
        assertEquals("three", Sequences.next(listOf("one", "two"), Sequences.EN))
        assertEquals("mercredi", Sequences.next(listOf("Lundi", "MARDI"), Sequences.FR))
        assertEquals("january", Sequences.next(listOf("november", "december"), Sequences.EN))
        assertEquals("spring", Sequences.next(listOf("autumn", "winter"), Sequences.EN))
        assertEquals("tuesday", Sequences.next(listOf("sunday", "monday"), Sequences.EN))
        assertEquals("february", Sequences.next(listOf("december", "january"), Sequences.EN))
        assertEquals("mardi", Sequences.next(listOf("dimanche", "lundi"), Sequences.FR))
        assertEquals("twenty", Sequences.next(listOf("I", "said", "eighteen", "nineteen"), Sequences.EN))
    }

    @Test
    fun oneItemOrABrokenSeriesGivesNothing() {
        // Spec: N-4
        assertNull(Sequences.next(null, Sequences.EN))
        assertNull(Sequences.next(listOf("one"), Sequences.EN))
        assertNull(Sequences.next(listOf("one", "three"), Sequences.EN))
        assertNull(Sequences.next(listOf("two", "one"), Sequences.EN))
        // The end of a series that does not wrap.
        assertNull(Sequences.next(listOf("nineteen", "twenty"), Sequences.EN))
        assertNull(Sequences.next(listOf("neuvième", "dixième"), Sequences.FR))
        // The other language's series are not looked at.
        assertNull(Sequences.next(listOf("lundi", "mardi"), Sequences.EN))
    }
}
