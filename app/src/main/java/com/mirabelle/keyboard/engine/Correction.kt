package com.mirabelle.keyboard.engine

import kotlin.math.roundToInt

/**
 * When Space may apply a correction (W-13, W-14): the best correction must beat the next one by
 * [margin] (Zipf points), and no other correction may be closer to the taps by more than [slack]
 * (edit units). A larger margin or a smaller slack corrects less often.
 */
data class SpaceRule(val margin: Double, val slack: Double) {
    companion object {
        val NORMAL = SpaceRule(TuningConfig.SPACE_MARGIN, TuningConfig.SPACE_COST_SLACK)
        val GENTLE = SpaceRule(1.0, 0.3)
        val BOLD = SpaceRule(0.3, 0.8)

        const val MARGIN_MAX = 2.0
        const val SLACK_MAX = 1.5

        /** Custom values move in steps of this much (a slider step): tenths. */
        const val STEP = 0.1
        private const val STEPS_PER_UNIT = 10

        /** [value] rounded to a [STEP] within 0..[max]. */
        fun snap(value: Double, max: Double): Double =
            if (value.isNaN()) 0.0 else (value.coerceIn(0.0, max) * STEPS_PER_UNIT).roundToInt().toDouble() / STEPS_PER_UNIT
    }
}

/** Settings → Typing → Correction (W-13): how readily Space corrects. */
enum class CorrectionLevel(val label: String) {
    OFF("Off"),
    GENTLE("Gentle"),
    NORMAL("Normal"),
    BOLD("Bold"),
    CUSTOM("Custom");

    /** The Space rule of this level, with [custom] for [CUSTOM]; null when Space never corrects. */
    fun rule(custom: SpaceRule): SpaceRule? = when (this) {
        OFF -> null
        GENTLE -> SpaceRule.GENTLE
        NORMAL -> SpaceRule.NORMAL
        BOLD -> SpaceRule.BOLD
        CUSTOM -> SpaceRule(SpaceRule.snap(custom.margin, SpaceRule.MARGIN_MAX), SpaceRule.snap(custom.slack, SpaceRule.SLACK_MAX))
    }

    companion object {
        /**
         * The stored level: [stored] when it names one; otherwise the older on/off switch,
         * [spaceAccepts], gives [NORMAL] or [OFF].
         */
        fun of(stored: String?, spaceAccepts: Boolean): CorrectionLevel =
            entries.firstOrNull { it.name == stored } ?: if (spaceAccepts) NORMAL else OFF
    }
}
