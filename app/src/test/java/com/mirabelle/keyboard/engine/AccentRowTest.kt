package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccentRowTest {

    // A keyboard 400 wide, keys 40 x 50; "e" held at x = 100 on the top row (top 0).
    private fun row(cx: Float = 100f, keyTop: Float = 0f) =
        AccentRow(listOf("e", "é", "è", "ê", "ë"), cx, keyTop, cell = 40f, height = 50f, width = 400f)

    @Test
    fun theLetterSitsUnderTheFingerAndStartsHighlighted() {
        // Spec: K-6
        val r = row()
        assertEquals(100f, r.left + 20f, 0.01f)
        assertEquals(0, r.highlighted)
        assertNull(r.release()) // the letter itself changes nothing
    }

    @Test
    fun accentsGoTowardsTheSideWithRoom() {
        // Spec: K-6
        val r = row(cx = 380f)
        assertTrue(r.right <= 400f)
        assertEquals(380f, r.right - 20f, 0.01f) // the letter is last, under the finger
        r.move(300f, 25f)
        assertEquals("è", r.release())
    }

    @Test
    fun slidingSidewaysPicksAnAccent() {
        // Spec: K-6
        val r = row()
        r.move(205f, 10f) // third cell after the letter's
        assertEquals("ê", r.release())
        r.move(1000f, 10f) // past the end: the last one
        assertEquals("ë", r.release())
    }

    @Test
    fun theRowSitsAboveTheKeyOrAsHighAsFits() {
        // Spec: K-6
        assertEquals(0f, row(keyTop = 0f).top, 0.01f)
        assertEquals(50f, row(keyTop = 100f).top, 0.01f)
    }

    @Test
    fun farAboveOrBelowHighlightsNothing() {
        // Spec: K-6
        val r = row(keyTop = 100f) // row from 50 to 100
        r.move(140f, 200f)
        assertNull(r.highlighted)
        assertNull(r.release())
        r.move(140f, 60f)
        assertEquals("é", r.release())
    }
}
