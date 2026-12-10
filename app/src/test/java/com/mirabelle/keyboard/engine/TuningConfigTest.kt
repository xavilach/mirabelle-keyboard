package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TuningConfigTest {

    @Test
    fun searchBudgetGrowsWithTheTypedLength() {
        // Spec: W-1
        assertEquals(0.0, TuningConfig.budget(0), 0.0)
        assertEquals(0.0, TuningConfig.budget(1), 0.0)
        assertEquals(0.7, TuningConfig.budget(2), 0.0)
        assertEquals(1.1, TuningConfig.budget(3), 0.0)
        assertEquals(1.1, TuningConfig.budget(4), 0.0)
        assertEquals(1.7, TuningConfig.budget(5), 0.0)
        assertEquals(1.7, TuningConfig.budget(6), 0.0)
        assertEquals(2.3, TuningConfig.budget(7), 0.0)
        assertEquals(2.3, TuningConfig.budget(20), 0.0)
    }

    @Test
    fun letterCostsAreOrdered() {
        // Spec: W-1
        assertTrue(TuningConfig.SUB_NEAR < TuningConfig.SUB_FAR)
        assertTrue(TuningConfig.INSERT_DOUBLE < TuningConfig.INSERT_SLIP)
        assertTrue(TuningConfig.INSERT_SLIP < TuningConfig.INSERT)
        assertTrue(TuningConfig.DELETE_DOUBLE < TuningConfig.DELETE)
        assertTrue(TuningConfig.COMPLETION_BUDGET <= TuningConfig.budget(3))
    }
}
