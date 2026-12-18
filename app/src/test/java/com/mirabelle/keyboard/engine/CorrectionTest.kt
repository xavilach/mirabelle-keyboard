package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CorrectionTest {

    @Test
    fun eachLevelIsAFixedRule() {
        // Spec: W-13
        val custom = SpaceRule(1.2, 0.4)
        assertNull(CorrectionLevel.OFF.rule(custom))
        assertEquals(SpaceRule(TuningConfig.SPACE_MARGIN, TuningConfig.SPACE_COST_SLACK), CorrectionLevel.NORMAL.rule(custom))
        assertEquals(SpaceRule.GENTLE, CorrectionLevel.GENTLE.rule(custom))
        assertEquals(SpaceRule.BOLD, CorrectionLevel.BOLD.rule(custom))
        assertEquals(listOf("Off", "Gentle", "Normal", "Bold", "Custom"), CorrectionLevel.entries.map { it.label })
    }

    @Test
    fun gentleIsStricterAndBoldLooserThanNormal() {
        // Spec: W-13
        assertTrue(SpaceRule.GENTLE.margin > SpaceRule.NORMAL.margin)
        assertTrue(SpaceRule.GENTLE.slack < SpaceRule.NORMAL.slack)
        assertTrue(SpaceRule.BOLD.margin < SpaceRule.NORMAL.margin)
        assertTrue(SpaceRule.BOLD.slack > SpaceRule.NORMAL.slack)
    }

    @Test
    fun theStoredLevelOrTheOldSwitch() {
        // Spec: W-13
        assertEquals(CorrectionLevel.BOLD, CorrectionLevel.of("BOLD", spaceAccepts = false))
        assertEquals(CorrectionLevel.CUSTOM, CorrectionLevel.of("CUSTOM", spaceAccepts = true))
        assertEquals(CorrectionLevel.NORMAL, CorrectionLevel.of(null, spaceAccepts = true))
        assertEquals(CorrectionLevel.OFF, CorrectionLevel.of(null, spaceAccepts = false))
        assertEquals(CorrectionLevel.NORMAL, CorrectionLevel.of("LOUD", spaceAccepts = true))
    }

    @Test
    fun customValuesSnapToStepsWithinTheirRange() {
        // Spec: W-14
        assertEquals(SpaceRule(1.2, 0.4), CorrectionLevel.CUSTOM.rule(SpaceRule(1.2, 0.4)))
        assertEquals(SpaceRule(0.7, 0.3), CorrectionLevel.CUSTOM.rule(SpaceRule(0.66, 0.34)))
        val clamped = CorrectionLevel.CUSTOM.rule(SpaceRule(5.0, -1.0))!!
        assertEquals(SpaceRule.MARGIN_MAX, clamped.margin, 1e-9)
        assertEquals(0.0, clamped.slack, 1e-9)
        assertEquals(1.5, SpaceRule.snap(9.0, SpaceRule.SLACK_MAX), 1e-9)
        assertEquals(0.0, SpaceRule.snap(Double.NaN, SpaceRule.MARGIN_MAX), 1e-9)
        assertEquals(0.1, SpaceRule.STEP, 1e-9)
        assertEquals(2.0, SpaceRule.MARGIN_MAX, 1e-9)
    }
}
