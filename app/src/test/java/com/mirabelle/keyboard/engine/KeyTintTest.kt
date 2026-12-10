package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyTintTest {

    private val gold = 0xFFE9B730.toInt()

    private fun rgb(c: Int) = Triple((c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF)

    @Test
    fun everyShadeKeepsTheGoldHue() {
        // Spec: K-7
        val (r0, g0, b0) = rgb(gold)
        for (level in 1..KeyTint.LEVELS) {
            val c = KeyTint.shade(gold, level)
            assertEquals(0xFF, (c ushr 24) and 0xFF)
            val (r, g, b) = rgb(c)
            // Darkened towards black only: the channels keep the accent's proportions.
            assertEquals(g0.toDouble() / r0, g.toDouble() / r, 0.02)
            assertEquals(b0.toDouble() / r0, b.toDouble() / r, 0.03)
        }
    }

    @Test
    fun likelierLettersAreBrighterGold() {
        // Spec: K-7
        var last = 0
        for (level in 1..KeyTint.LEVELS) {
            val r = rgb(KeyTint.shade(gold, level)).first
            assertTrue(r > last)
            last = r
        }
        assertEquals(0xE9 * KeyTint.MAX_SHADE, last.toDouble(), 1.0)
        assertEquals(0xE9 * KeyTint.MIN_SHADE, rgb(KeyTint.shade(gold, 1)).first.toDouble(), 1.0)
    }
}
