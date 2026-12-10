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

    @Test
    fun theRowTurnsLeftOnlyWhenTheAccentsDoNotFitOnTheRight() {
        // Spec: K-6
        // 5 cells of 40 from the letter's left edge: they fit up to cx = 220 on a 400 keyboard.
        val fits = row(cx = 220f)
        assertEquals(200f, fits.left, 0.01f)
        assertEquals("e", fits.labels.first())
        val turns = row(cx = 221f)
        assertEquals("e", turns.labels.last())
        assertEquals(41f, turns.left, 0.01f) // the letter's cell is under the finger: 221 - 20 + 40 - 200
        assertEquals(241f, turns.right, 0.01f)
        assertEquals(4, turns.highlighted)
        assertEquals(listOf("ë", "ê", "è", "é", "e"), turns.labels)
    }

    @Test
    fun theRowStaysOnTheKeyboard() {
        // Spec: K-6
        assertEquals(0f, row(cx = 10f).left, 0.01f) // would start at -10
        val r = AccentRow(listOf("e", "é", "è", "ê", "ë"), 390f, 0f, cell = 40f, height = 50f, width = 400f)
        assertEquals(200f, r.left, 0.01f) // would start at 210
        assertEquals(400f, r.right, 0.01f)
        // Wider than the keyboard: from the left edge.
        assertEquals(0f, AccentRow(listOf("e", "é", "è"), 50f, 0f, cell = 40f, height = 50f, width = 100f).left, 0.01f)
    }

    @Test
    fun theHighlightFollowsTheFingerUpToAKeyHeightAway() {
        // Spec: K-6
        val r = row(keyTop = 100f) // row from 50 to 100, height 50
        assertEquals(50f, r.height, 0f)
        r.move(85f, 0f) // exactly one key-height above the row: still in
        assertEquals(0, r.highlighted)
        r.move(125f, -0.5f)
        assertNull(r.highlighted)
        r.move(125f, 150f) // exactly one key-height below the row: still in
        assertEquals(1, r.highlighted)
        r.move(125f, 150.5f)
        assertNull(r.highlighted)
        r.move(-100f, 75f) // far left: the first cell
        assertEquals(0, r.highlighted)
        r.move(159.9f, 75f)
        assertEquals(1, r.highlighted)
        r.move(160f, 75f)
        assertEquals(2, r.highlighted)
    }
}
