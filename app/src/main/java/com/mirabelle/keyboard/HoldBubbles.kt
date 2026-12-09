package com.mirabelle.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.View

/**
 * Bubbles drawn over the keyboard while a key is held: one choice per slide direction, placed
 * that way from the key, the one the finger points at filled with the accent. Draws only;
 * touches go through to the keys underneath.
 */
class HoldBubbles(context: Context) : View(context) {

    private var centerX = 0f
    private var centerY = 0f
    private var choices: Map<Char, String> = emptyMap()
    private var target: Char? = null

    private val density = resources.displayMetrics.density
    private val distance = 58f * density
    private val bubbleHeight = 38f * density
    private val pad = 12f * density
    private val box = RectF()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.kb_mod_pressed) }
    private val fillOn = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.kb_accent) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15f, resources.displayMetrics)
    }

    init {
        isClickable = false
        isFocusable = false
    }

    /**
     * Takes no room of its own: it only fills the keyboard once the keyboard has its size
     * (an exact measure). Asked for "up to" a size, it would take the whole window.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        fun size(spec: Int) = if (MeasureSpec.getMode(spec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(spec) else 0
        setMeasuredDimension(size(widthMeasureSpec), size(heightMeasureSpec))
    }

    /** Shows [choices] (direction -> label) around ([x], [y]), in this view's coordinates. */
    fun show(x: Float, y: Float, choices: Map<Char, String>) {
        centerX = x
        centerY = y
        this.choices = choices
        target = null
        invalidate()
    }

    /** Fills the bubble for [direction] (null: none). */
    fun point(direction: Char?) {
        if (direction == target) return
        target = direction
        invalidate()
    }

    fun hide() {
        if (choices.isEmpty()) return
        choices = emptyMap()
        target = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for ((dir, label) in choices) {
            val (ux, uy) = OFFSETS[dir] ?: continue
            val w = text.measureText(label) + 2 * pad
            var cx = centerX + ux * distance
            var cy = centerY + uy * distance
            // Keep each bubble on screen.
            cx = cx.coerceIn(w / 2, width - w / 2)
            cy = cy.coerceIn(bubbleHeight / 2, height - bubbleHeight / 2)
            box.set(cx - w / 2, cy - bubbleHeight / 2, cx + w / 2, cy + bubbleHeight / 2)
            val on = dir == target
            canvas.drawRoundRect(box, bubbleHeight / 2, bubbleHeight / 2, if (on) fillOn else fill)
            text.color = context.getColor(if (on) R.color.kb_on_accent else R.color.kb_text)
            canvas.drawText(label, cx, cy - (text.ascent() + text.descent()) / 2, text)
        }
    }

    companion object {
        private const val D = 0.7071f

        /** Unit offsets per direction: u up, e up-right, r right, f down-right, d down, l left. */
        val OFFSETS = mapOf(
            'u' to (0f to -1f),
            'e' to (D to -D),
            'r' to (1f to 0f),
            'f' to (D to D),
            'd' to (0f to 1f),
            'l' to (-1f to 0f)
        )
    }
}
