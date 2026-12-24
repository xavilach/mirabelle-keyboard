package com.mirabelle.keyboard.engine

/** The keyboard's height from the Settings choices: its size and the number row (K-3, K-20, K-21). */
object KeyboardSize {
    /** The sizes Settings offers, in percent of the standard height. */
    val PERCENTS = listOf(80, 90, 100, 110, 120, 130)
    const val DEFAULT_PERCENT = 100

    /** Weights of the body's rows: three letter rows (third row +0.1 below its keys) and the bottom row. */
    const val ROW3_EXTRA = 0.1f
    const val LETTER_ROWS = 3f + ROW3_EXTRA
    const val BOTTOM_ROW = 1f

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

    /** Extra height below the third row's drawn keys, absorbing downward thumb drift above Space (K-5). */
    fun row3Extra(base: Float, percent: Int): Float =
        base * clamp(percent) / 100f * ROW3_EXTRA / (LETTER_ROWS + BOTTOM_ROW)
}
