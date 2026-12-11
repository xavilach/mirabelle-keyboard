package com.mirabelle.keyboard.engine

import kotlin.math.abs

/**
 * Space slides the cursor (K-11): past [SLOP_DP] the press is a slide, and each [STEP_DP]
 * after that moves the cursor one character. A press that has not travelled [SLOP_DP] +
 * [STEP_DP] has moved the cursor no step and is still a tap.
 */
object SpaceSlide {
    const val SLOP_DP = 14f
    const val STEP_DP = 9f

    /** Characters the cursor has moved after the finger travelled [dx] px sideways (negative = left). */
    fun chars(dx: Float, density: Float): Int {
        val beyond = (abs(dx) - SLOP_DP * density).coerceAtLeast(0f)
        val steps = (beyond / (STEP_DP * density)).toInt()
        return if (dx < 0) -steps else steps
    }
}
