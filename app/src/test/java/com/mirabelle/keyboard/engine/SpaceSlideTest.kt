package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class SpaceSlideTest {
    @Test
    fun aSmallDriftMovesNothing() {
        // Spec: K-11
        assertEquals(0, SpaceSlide.chars(0f, 1f))
        assertEquals(0, SpaceSlide.chars(14f, 1f))
        assertEquals(0, SpaceSlide.chars(22.9f, 1f))
        assertEquals(0, SpaceSlide.chars(-22.9f, 1f))
    }

    @Test
    fun eachStepPastTheSlopMovesOneCharacter() {
        // Spec: K-11
        assertEquals(1, SpaceSlide.chars(23f, 1f))
        assertEquals(1, SpaceSlide.chars(31.9f, 1f))
        assertEquals(2, SpaceSlide.chars(32f, 1f))
        assertEquals(-2, SpaceSlide.chars(-32f, 1f))
        assertEquals(-1, SpaceSlide.chars(-23f, 1f))
    }

    @Test
    fun distancesScaleWithDensity() {
        // Spec: K-11
        assertEquals(0, SpaceSlide.chars(60f, 3f))
        assertEquals(1, SpaceSlide.chars(69f, 3f))
        assertEquals(-3, SpaceSlide.chars(-3.5f * 41f, 3.5f))
    }
}
