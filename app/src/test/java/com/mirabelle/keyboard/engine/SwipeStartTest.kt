package com.mirabelle.keyboard.engine

import kotlin.math.hypot
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeStartTest {
    // A 142 x 198 px key, as on a 1440 px wide phone.
    private val key = SwipeStart.Key(left = 932f, top = 410f, width = 142f, height = 198f)
    private val keyWidth = 142f
    private val slop = keyWidth * TuningConfig.SWIPE_START_KEYS

    @Test
    fun aSlideThatLeavesTheKeyFarEnoughIsASwipe() {
        // Spec: K-2
        assertTrue(SwipeStart.starts(key, 1000f, 500f, 1000f + slop + 1f, 500f, keyWidth, midWord = false))
        assertTrue(SwipeStart.starts(key, 1000f, 500f, 1000f, 500f - slop - 1f, keyWidth, midWord = false))
    }

    @Test
    fun aDriftInsideThePressedKeyStaysATap() {
        // Spec: K-2
        // Down near the bottom of the key, up near its top: longer than the slop, still on the key.
        assertTrue(hypot(1056f - 1006f, 438f - 600f) > slop)
        assertFalse(SwipeStart.starts(key, 1006f, 600f, 1056f, 438f, keyWidth, midWord = false))
        assertFalse(SwipeStart.starts(key, 1000f, 500f, key.left, key.top, keyWidth, midWord = false))
    }

    @Test
    fun aShortSlideOntoTheNextKeyStaysATap() {
        // Spec: K-2
        val justOutside = key.left + key.width
        assertFalse(SwipeStart.starts(key, justOutside - 10f, 500f, justOutside + 10f, 500f, keyWidth, midWord = false))
        assertFalse(SwipeStart.starts(key, justOutside - 10f, 500f, justOutside - 10f + slop, 500f, keyWidth, midWord = false))
        assertTrue(SwipeStart.starts(key, justOutside - 10f, 500f, justOutside - 9f + slop, 500f, keyWidth, midWord = false))
    }

    @Test
    fun aSlideInTheMiddleOfATypedWordStaysATap() {
        // Spec: K-2
        assertFalse(SwipeStart.starts(key, 1000f, 500f, 1400f, 100f, keyWidth, midWord = true))
    }

    @Test
    fun withoutAKnownKeyOnlyTheDistanceCounts() {
        // Spec: K-2
        assertFalse(SwipeStart.starts(null, 0f, 0f, slop, 0f, keyWidth, midWord = false))
        assertTrue(SwipeStart.starts(null, 0f, 0f, slop + 1f, 0f, keyWidth, midWord = false))
    }

    @Test
    fun aKeyContainsItsLeftAndTopEdgesOnly() {
        // Spec: K-2
        assertTrue(key.contains(key.left, key.top))
        assertFalse(key.contains(key.left + key.width, key.top))
        assertFalse(key.contains(key.left, key.top + key.height))
        assertFalse(key.contains(key.left - 1f, key.top))
        assertFalse(key.contains(key.left, key.top - 1f))
    }
}
