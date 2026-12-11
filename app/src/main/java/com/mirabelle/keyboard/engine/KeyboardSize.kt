package com.mirabelle.keyboard.engine

/** The keyboard's height from the Settings choices: its size and the number row (K-3, K-20, K-21). */
object KeyboardSize {
    /** The sizes Settings offers, in percent of the standard height. */
    val PERCENTS = listOf(80, 90, 100, 110, 120, 130)
    const val DEFAULT_PERCENT = 100

    /** Weights of the body's rows: three letter rows and the slightly taller bottom row. */
    const val LETTER_ROWS = 3f
    const val BOTTOM_ROW = 1.1f

    /** [percent] if Settings offers it, else the nearest size it offers. */
    fun clamp(percent: Int): Int = PERCENTS.minBy { kotlin.math.abs(it - percent) }

    /**
     * The body's height for a standard height [base]: scaled by [percent], and one letter row
     * taller with the number row, so the letter keys keep their size.
     */
    fun bodyHeight(base: Float, percent: Int, numberRow: Boolean): Float {
        val scaled = base * clamp(percent) / 100f
        val rows = LETTER_ROWS + BOTTOM_ROW
        return if (numberRow) scaled * (rows + 1f) / rows else scaled
    }
}
