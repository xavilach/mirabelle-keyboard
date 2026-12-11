package com.mirabelle.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.View
import com.mirabelle.keyboard.engine.AccentRow

/**
 * Drawn over the keyboard: while a letter is held, its accent row ([AccentRow]) shows above
 * it, the highlighted key gold. Draws only; the held key keeps the touch.
 */
class HoldBubbles(context: Context) : View(context) {

    private var row: AccentRow? = null

    private val density = resources.displayMetrics.density
    private val box = RectF()
    private val fillOn = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.kb_accent) }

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

    /** Shows [accents] over the keys; call [invalidate] when its highlight changes. */
    fun showRow(accents: AccentRow) {
        row = accents
        invalidate()
    }

    fun hideRow() {
        if (row == null) return
        row = null
        invalidate()
    }

    private val rowText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 24f, resources.displayMetrics)
    }
    private val rowFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.kb_key_pressed) }

    private fun drawRow(canvas: Canvas, r: AccentRow) {
        val radius = 10f * density
        box.set(r.left, r.top, r.right, r.top + r.height)
        canvas.drawRoundRect(box, radius, radius, rowFill)
        val cell = (r.right - r.left) / r.labels.size
        r.labels.forEachIndexed { i, label ->
            val on = r.highlighted == i
            val x = r.left + cell * i
            if (on) {
                box.set(x + 3 * density, r.top + 3 * density, x + cell - 3 * density, r.top + r.height - 3 * density)
                canvas.drawRoundRect(box, radius, radius, fillOn)
            }
            rowText.color = context.getColor(if (on) R.color.kb_on_accent else R.color.kb_text)
            canvas.drawText(label, x + cell / 2, r.top + r.height / 2 - (rowText.ascent() + rowText.descent()) / 2, rowText)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        row?.let { drawRow(canvas, it) }
    }
}
