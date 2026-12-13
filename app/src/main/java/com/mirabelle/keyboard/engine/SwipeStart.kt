package com.mirabelle.keyboard.engine

import kotlin.math.hypot

/**
 * When a slide that started on a letter becomes a swipe (K-2): only once the finger has left
 * the key it pressed and travelled [TuningConfig.SWIPE_START_KEYS] key widths, and never in the
 * middle of a word typed by taps. A press that drifts inside its key, or a sloppy tap while
 * typing a word, stays the tap it was.
 */
object SwipeStart {
    /** Left, top, width and height of the pressed key, in the same pixels as the touch. */
    data class Key(val left: Float, val top: Float, val width: Float, val height: Float) {
        fun contains(x: Float, y: Float) = x >= left && x < left + width && y >= top && y < top + height
    }

    /**
     * Whether the press that went down at ([downX], [downY]) on [pressed] and is now at ([x],
     * [y]) becomes a swipe. [midWord]: letters of the word being typed were tapped before this
     * press.
     */
    fun starts(pressed: Key?, downX: Float, downY: Float, x: Float, y: Float, keyWidth: Float, midWord: Boolean): Boolean {
        if (midWord) return false
        if (pressed != null && pressed.contains(x, y)) return false
        return hypot(x - downX, y - downY) > keyWidth * TuningConfig.SWIPE_START_KEYS
    }
}
