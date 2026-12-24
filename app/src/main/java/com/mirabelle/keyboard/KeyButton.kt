package com.mirabelle.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.util.TypedValue
import android.widget.Button

/**
 * A key whose label sits in the middle and whose long-press hint (accents, ☺) is drawn
 * small in the top-right corner, so the hint never pushes the label off centre.
 */
@SuppressLint("AppCompatCustomView")
class KeyButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    defStyleRes: Int = 0
) : Button(context, attrs, defStyleAttr, defStyleRes) {

    /** Text drawn in the top-right corner; blank for none. */
    var cornerHint: String = ""
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /** Colour of [cornerHint] (grey by default; Enter's is dark on the gold). */
    var hintColor: Int
        get() = hintPaint.color
        set(value) {
            hintPaint.color = value
            invalidate()
        }

    /** Space between the key's cell and its visible background, so the hint stays inside it. */
    var insetX = 0
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    var insetY = 0
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    var insetBottom = 0
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /** Drawn in the middle of the key in place of a text label (the 123 key's mirabelle). */
    var centerIcon: Drawable? = null
        set(value) {
            field = value
            invalidate()
        }

    /** Icon size as a share of the key's smaller side. */
    var iconScale = 0.62f

    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10f, resources.displayMetrics)
        color = context.getColor(R.color.kb_subtext)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bottom = if (insetBottom > 0) insetBottom else insetY
        centerIcon?.let { icon ->
            val drawHeight = height - insetY - bottom
            val size = (minOf(width - 2 * insetX, drawHeight) * iconScale).toInt()
            val left = (width - size) / 2
            val top = insetY + (drawHeight - size) / 2
            icon.setBounds(left, top, left + size, top + size)
            icon.draw(canvas)
        }
        if (cornerHint.isBlank()) return
        val pad = 3f * resources.displayMetrics.density
        val x = width - insetX - pad
        val y = insetY + pad - hintPaint.ascent()
        canvas.drawText(cornerHint, x, y, hintPaint)
    }
}
