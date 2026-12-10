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
        // A row with a wide key: ⇧ takes 1.5 of 3.5, scaled to 2.
        val d = KeyGeometry.centers(listOf(listOf("a", "b"), listOf("⇧", "x", "y")))
        val scale = 2f / 3.5f
        assertAt(1.5f * scale + 0.5f * scale, 1.5f, d['x'])
        assertAt(2.5f * scale + 0.5f * scale, 1.5f, d['y'])
        assertTrue(d.keys == setOf('a', 'b', 'x', 'y'))
    }
}
