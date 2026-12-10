package com.mirabelle.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import com.mirabelle.keyboard.engine.AccentRow
import com.mirabelle.keyboard.engine.MenuTracker

/**
 * Drawn over the keyboard. While the mirabelle key is held, the keys grey out and a mirabelle
 * tree grows from the key ([MenuTracker]): a trunk to the
 * fork, branches to the bubbles, the one under the finger filled gold like the fruit. Each
 * level's branches grow in over [MENU_GROW_MS]. While a letter is held, its accent row
 * ([AccentRow]) shows above it, the highlighted key gold. Draws only; the held key keeps the touch.
 */
class HoldBubbles(context: Context) : View(context) {

    private var menu: MenuTracker? = null
    private var row: AccentRow? = null

    /** When each open level started growing. */
    private val grownAt = ArrayList<Long>()

    private val density = resources.displayMetrics.density
    private val bubbleHeight = 40f * density
    private val pad = 14f * density
    private val box = RectF()
    private val path = Path()
    private val veil = Paint().apply { color = context.getColor(R.color.kb_bg); alpha = 225 }
    private val wood = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.kb_branch)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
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

    /** Greys the keyboard and grows [tracker]'s tree; call [invalidate] when it changes. */
    fun showMenu(tracker: MenuTracker) {
        menu = tracker
        grownAt.clear()
        invalidate()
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

    fun hideMenu() {
        if (menu == null) return
        menu = null
        grownAt.clear()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        row?.let { drawRow(canvas, it) }
        val m = menu ?: return
        val now = SystemClock.uptimeMillis()
        val levels = m.levels
        while (grownAt.size > levels.size) grownAt.removeAt(grownAt.size - 1)
        while (grownAt.size < levels.size) grownAt += now
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), veil)
        var growing = false
        levels.forEachIndexed { l, level ->
            val p = ((now - grownAt[l]).toFloat() / MENU_GROW_MS).coerceIn(0f, 1f)
            if (p < 1f) growing = true
            // The root first grows its trunk, then its branches.
            if (l == 0) {
                wood.strokeWidth = 7f * density
                branch(canvas, m.cx, m.cy, m.fork.first, m.fork.second, (p / MenuTracker.TRUNK_SHARE).coerceAtMost(1f))
            }
            val branchP = MenuTracker.branchProgress(p, root = l == 0)
            wood.strokeWidth = (if (l == 0) 4f else 3f) * density
            for ((x, y) in level.points) branch(canvas, level.from.first, level.from.second, x, y, branchP)
        }
        levels.forEachIndexed { l, level ->
            val p = ((now - grownAt[l]).toFloat() / MENU_GROW_MS).coerceIn(0f, 1f)
            val scale = MenuTracker.bubbleScale(p, root = l == 0)
            if (scale == 0f) return@forEachIndexed
            level.items.forEachIndexed { i, item ->
                val (cx, cy) = level.points[i]
                val w = (text.measureText(item.label) + 2 * pad) * scale
                val h = bubbleHeight * scale
                val x = cx.coerceIn(w / 2, width - w / 2)
                box.set(x - w / 2, cy - h / 2, x + w / 2, cy + h / 2)
                val on = m.highlighted == (l to i)
                canvas.drawRoundRect(box, h / 2, h / 2, if (on) fillOn else fill)
                if (scale == 1f) {
                    text.color = context.getColor(if (on) R.color.kb_on_accent else R.color.kb_text)
                    canvas.drawText(item.label, x, cy - (text.ascent() + text.descent()) / 2, text)
                }
            }
        }
        if (growing) postInvalidateOnAnimation()
    }

    /** A branch from (x0, y0) to (x1, y1), bowed upwards like a bough, drawn up to [t] of its length. */
    private fun branch(canvas: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, t: Float) {
        if (t <= 0f) return
        val mx = (x0 + x1) / 2
        val my = (y0 + y1) / 2
        // Bend: the control point sits off the middle, towards the top-left.
        val dx = x1 - x0
        val dy = y1 - y0
        val qx = mx + dy * BOW
        val qy = my - dx * BOW
        path.reset()
        path.moveTo(x0, y0)
        val steps = 12
        for (k in 1..steps) {
            val s = t * k / steps
            val u = 1 - s
            path.lineTo(u * u * x0 + 2 * u * s * qx + s * s * x1, u * u * y0 + 2 * u * s * qy + s * s * y1)
        }
        canvas.drawPath(path, wood)
    }

    companion object {
        /** How long a level of the tree takes to grow in. */
        const val MENU_GROW_MS = 220L

        /** How much a branch bows, as a share of its length. */
        private const val BOW = 0.12f
    }
}
