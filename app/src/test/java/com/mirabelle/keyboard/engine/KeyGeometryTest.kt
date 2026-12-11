package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyGeometryTest {

    private fun assertAt(x: Float, y: Float, p: Pair<Float, Float>?) {
        assertEquals(x, p!!.first, 1e-4f)
        assertEquals(y, p.second, 1e-4f)
    }

    @Test
    fun qwertyCentresAreInKeyUnits() {
        // Spec: W-1, K-5
        val c = KeyGeometry.centers(KeyLayouts.QWERTY)
        assertAt(0.5f, 0.5f, c['q'])
        assertAt(9.5f, 0.5f, c['p'])
        assertAt(0.5f, 1.5f, c['a'])
        assertAt(8.5f, 1.5f, c['l'])
        // ⇧ and ⌫ are 1.5 wide, so the bottom letters start after one and a half keys.
        assertAt(2.0f, 2.5f, c['z'])
        assertAt(8.0f, 2.5f, c['m'])
        assertEquals(26, c.size)
        assertFalse('\'' in c)
    }

    @Test
    fun azertyHasTheFrenchRows() {
        // Spec: K-1, W-1
        val c = KeyGeometry.centers(KeyLayouts.AZERTY)
        assertAt(0.5f, 0.5f, c['a'])
        assertAt(1.5f, 0.5f, c['z'])
        assertAt(9.5f, 1.5f, c['m'])
        assertAt(2.0f, 2.5f, c['w'])
        assertEquals(26, c.size)
    }

    @Test
    fun aNineLetterRowIsCentredWithHalfAKeyEachSide() {
        // Spec: W-1
        val rows = listOf("qwertyuiop".map { it.toString() }, "asdfghjkl".map { it.toString() })
        val c = KeyGeometry.centers(rows)
        assertAt(1.0f, 1.5f, c['a'])
        assertAt(9.0f, 1.5f, c['l'])
    }

    @Test
    fun widerRowsAreScaledToTheFirstRowsWidth() {
        // Spec: W-1
        val rows = listOf(listOf("a", "b"), listOf("c", "d", "e", "f"))
        val c = KeyGeometry.centers(rows)
        assertAt(0.5f, 0.5f, c['a'])
        assertAt(0.25f, 1.5f, c['c'])
        assertAt(1.75f, 1.5f, c['f'])
        // A full row leaves ⇧ nothing: it is one key wide, and the row of 3 is scaled to 2.
        val d = KeyGeometry.centers(listOf(listOf("a", "b"), listOf("⇧", "x", "y")))
        val scale = 2f / 3f
        assertAt(1.5f * scale, 1.5f, d['x'])
        assertAt(2.5f * scale, 1.5f, d['y'])
        assertTrue(d.keys == setOf('a', 'b', 'x', 'y'))
    }

    @Test
    fun bepoFitsAllLettersInTenColumns() {
        // Spec: K-19
        val c = KeyGeometry.centers(KeyLayouts.BEPO)
        assertAt(0.5f, 0.5f, c['b'])
        assertAt(1.5f, 0.5f, c['é'])
        assertAt(9.5f, 0.5f, c['w'])
        assertAt(0.5f, 1.5f, c['a'])
        assertAt(9.5f, 1.5f, c['m'])
        // ⇧ and ⌫ are one key wide beside eight keys: y sits in the second column.
        assertAt(1.5f, 2.5f, c['y'])
        assertAt(8.5f, 2.5f, c['f'])
        val letters = c.keys.filter { it in 'a'..'z' }
        assertEquals(26, letters.size)
    }

    @Test
    fun modifiersFillWhatTheRowLeaves() {
        // Spec: K-19, K-5
        assertEquals(listOf(1.5f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1.5f), KeyLayouts.keyWeights(KeyLayouts.QWERTY[2]))
        assertEquals(listOf(1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f), KeyLayouts.keyWeights(KeyLayouts.BEPO[2]))
        assertEquals(List(10) { 1f }, KeyLayouts.keyWeights(KeyLayouts.QWERTY[0]))
        for (rows in listOf(KeyLayouts.QWERTY, KeyLayouts.AZERTY, KeyLayouts.BEPO, KeyLayouts.SYMBOLS_123)) {
            for (row in rows) assertEquals(10f, KeyLayouts.keyWeights(row).sum() + if (row.size == 9 && "⇧" !in row) 1f else 0f, 1e-4f)
        }
    }
}
