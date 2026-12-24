package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardSizeTest {

    @Test
    fun theSizeScalesTheHeight() {
        // Spec: K-21
        assertEquals(236f, KeyboardSize.bodyHeight(236f, 100, numberRow = false), 1e-3f)
        assertEquals(188.8f, KeyboardSize.bodyHeight(236f, 80, numberRow = false), 1e-3f)
        assertEquals(306.8f, KeyboardSize.bodyHeight(236f, 130, numberRow = false), 1e-3f)
        assertEquals(listOf(80, 90, 100, 110, 120, 130), KeyboardSize.PERCENTS)
        assertEquals(100, KeyboardSize.DEFAULT_PERCENT)
    }

    @Test
    fun anUnofferedSizeTakesTheNearest() {
        // Spec: K-21
        assertEquals(80, KeyboardSize.clamp(10))
        assertEquals(130, KeyboardSize.clamp(400))
        assertEquals(110, KeyboardSize.clamp(108))
        assertEquals(100, KeyboardSize.clamp(100))
    }

    @Test
    fun theNumberRowAddsOneLetterRow() {
        // Spec: K-20
        val base = 236f
        val letterRow = base / (KeyboardSize.LETTER_ROWS + KeyboardSize.BOTTOM_ROW)
        assertEquals(base + letterRow, KeyboardSize.bodyHeight(base, 100, numberRow = true), 1e-3f)
        val big = KeyboardSize.bodyHeight(base, 120, numberRow = true)
        assertEquals(base * 1.2f + letterRow * 1.2f, big, 1e-3f)
    }

    @Test
    fun thirdRowExtraScalesWithHeightSetting() {
        // Spec: K-5, K-21
        val base = 236f
        assertEquals(4.1f, KeyboardSize.LETTER_ROWS + KeyboardSize.BOTTOM_ROW, 1e-5f)
        val extra = KeyboardSize.row3Extra(base, 100)
        assertEquals(base * KeyboardSize.ROW3_EXTRA / 4.1f, extra, 1e-3f)
        assertEquals(extra * 1.2f, KeyboardSize.row3Extra(base, 120), 1e-3f)
        assertEquals(extra * 0.8f, KeyboardSize.row3Extra(base, 80), 1e-3f)
    }
}
