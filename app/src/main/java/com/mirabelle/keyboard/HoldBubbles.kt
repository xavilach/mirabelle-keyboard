package com.mirabelle.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.View
import com.mirabelle.keyboard.engine.MenuTracker

/**
 * Drawn over the whole keyboard while the mirabelle key is held: the keys grey out and the
 * menu tree's bubbles ([MenuTracker]) sit on top, the one under the finger filled with the
 * accent. Draws only; the held key keeps the touch.
 */
class HoldBubbles(context: Context) : View(context) {

    private var menu: MenuTracker? = null

    private val density = resources.displayMetrics.density
    private val bubbleHeight = 40f * density
    private val pad = 14f * density
    private val box = RectF()
    private val veil = Paint().apply { color = context.getColor(R.color.kb_bg); alpha = 220 }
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

    /** Greys the keyboard and shows [tracker]'s bubbles; call [invalidate] when it changes. */
    fun showMenu(tracker: MenuTracker) {
        menu = tracker
        invalidate()
    }

    fun hideMenu() {
        if (menu == null) return
        menu = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val m = menu ?: return
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), veil)
        m.levels.forEachIndexed { l, level ->
            level.items.forEachIndexed { i, item ->
                val (cx, cy) = level.points[i]
                val w = text.measureText(item.label) + 2 * pad
                val x = cx.coerceIn(w / 2, width - w / 2)
                box.set(x - w / 2, cy - bubbleHeight / 2, x + w / 2, cy + bubbleHeight / 2)
                val on = m.highlighted == (l to i)
                canvas.drawRoundRect(box, bubbleHeight / 2, bubbleHeight / 2, if (on) fillOn else fill)
                text.color = context.getColor(if (on) R.color.kb_on_accent else R.color.kb_text)
                canvas.drawText(item.label, x, cy - (text.ascent() + text.descent()) / 2, text)
            }
        }
    }
}
