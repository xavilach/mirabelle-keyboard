package com.mirabelle.keyboard.engine

/**
 * Next-letter hint colours (K-7): the gold accent darkened towards black, from [MIN_SHADE] at
 * level 1 to [MAX_SHADE] at [LEVELS]. Never mixed with the grey key, so every shade stays gold.
 */
object KeyTint {
    const val LEVELS = 5
    const val MIN_SHADE = 0.5
    const val MAX_SHADE = 0.8

    /** [accent] (ARGB) at tint [level] (1..[LEVELS]), opaque. */
    fun shade(accent: Int, level: Int): Int {
        val f = MIN_SHADE + (MAX_SHADE - MIN_SHADE) * (level.coerceIn(1, LEVELS) - 1) / (LEVELS - 1)
        fun ch(shift: Int) = (((accent shr shift) and 0xFF) * f).toInt() shl shift
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }
}
