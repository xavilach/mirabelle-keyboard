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
 * A key whose label sits in the middle and whose long-press hint (accents, ☺) is drawn small
 * in the top-right corner, so the hint never pushes the label off centre. Flick marks are
 * drawn small at the middle of the side they are flicked to ([edgeHints]).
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

    /** Small text at the middle of each side: 'u' top, 'd' bottom, 'l' left, 'r' right. */
    var edgeHints: Map<Char, String> = emptyMap()
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /** Space between the key's cell and its visible background, so the hint stays inside it. */
    var insetX = 0
    var insetY = 0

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

    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10f, resources.displayMetrics)
        color = context.getColor(R.color.kb_subtext)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        centerIcon?.let { icon ->
            val size = (minOf(width - 2 * insetX, height - 2 * insetY) * iconScale).toInt()
            val left = (width - size) / 2
            val top = (height - size) / 2
            icon.setBounds(left, top, left + size, top + size)
            icon.draw(canvas)
        }
        val pad = 3f * resources.displayMetrics.density
        if (edgeHints.isNotEmpty()) {
            val mid = -(edgePaint.ascent() + edgePaint.descent()) / 2
            for ((side, text) in edgeHints) {
                val half = edgePaint.measureText(text) / 2
                when (side) {
                    'u' -> canvas.drawText(text, width / 2f, insetY + pad - edgePaint.ascent(), edgePaint)
                    'd' -> canvas.drawText(text, width / 2f, height - insetY - pad - edgePaint.descent(), edgePaint)
                    'l' -> canvas.drawText(text, insetX + pad + half, height / 2f + mid, edgePaint)
                    'r' -> canvas.drawText(text, width - insetX - pad - half, height / 2f + mid, edgePaint)
                }
            }
        }
        if (cornerHint.isBlank()) return
        val x = width - insetX - pad
        val y = insetY + pad - hintPaint.ascent()
        canvas.drawText(cornerHint, x, y, hintPaint)
    }
}
