package com.mirabelle.keyboard

import android.widget.Button
import com.mirabelle.keyboard.engine.KeyCenters
import com.mirabelle.keyboard.engine.KeyTouch

/** Key rectangle in keyboard-window pixels. */
data class KeyRect(val left: Float, val top: Float, val width: Float, val height: Float) {
    val centerX get() = left + width / 2f
    val centerY get() = top + height / 2f
}

class KeyCoordinateTracker {
    val centers = HashMap<Char, Pair<Float, Float>>()
    val rects = LinkedHashMap<Char, KeyRect>()
    var averageKeyWidthPx: Float = 90f
        private set

    private var generation = 0

    fun clear() {
        generation++
        centers.clear()
        rects.clear()
        unitCache = null
    }

    private var unitCache: Triple<Float, Float, KeyCenters>? = null

    /**
     * Key pitch in pixels: (centre-to-centre across, centre-to-centre down), measured from the
     * keys as drawn, so the engine can work in key units whatever the screen.
     */
    private fun pitch(): Pair<Float, Float>? {
        if (rects.size < 4) return null
        val byRow = centers.values.groupBy { (it.second / 4f).toInt() }.values
            .map { row -> row.sortedBy { it.first } }.sortedBy { it.first().second }
        val dx = byRow.flatMap { row -> row.zipWithNext { a, b -> b.first - a.first } }.filter { it > 0f }
        val rowYs = byRow.map { row -> row.map { it.second }.average().toFloat() }
        val dy = rowYs.zipWithNext { a, b -> b - a }.filter { it > 0f }
        if (dx.isEmpty() || dy.isEmpty()) return null
        return dx.sorted()[dx.size / 2] to dy.sorted()[dy.size / 2]
    }

    /** Key centres in key units (x in key pitches, y in rows), or null before layout. */
    fun unitCenters(): KeyCenters? {
        unitCache?.let { return it.third }
        val (px, py) = pitch() ?: return null
        val units = centers.mapValues { (_, c) -> (c.first / px) to (c.second / py) }
        unitCache = Triple(px, py, units)
        return units
    }

    /** A tap in window pixels converted to key units; NaN stays NaN. */
    fun toUnits(t: KeyTouch): KeyTouch {
        unitCenters()
        val (px, py) = unitCache?.let { it.first to it.second } ?: return KeyTouch(Float.NaN, Float.NaN, t.primaryChar)
        return KeyTouch(t.x / px, t.y / py, t.primaryChar)
    }

    fun registerKey(button: Button, char: Char, bottomExtra: Int = 0) {
        val gen = generation
        button.post {
            if (gen == generation && button.isAttachedToWindow && button.width > 0 && button.height > 0) {
                val loc = IntArray(2)
                button.getLocationInWindow(loc)
                val rect = KeyRect(loc[0].toFloat(), loc[1].toFloat(), button.width.toFloat(), button.height.toFloat())
                val key = char.lowercaseChar()
                rects[key] = rect
                val visualCenterY = rect.top + (rect.height - bottomExtra).coerceAtLeast(1f) / 2f
                centers[key] = rect.centerX to visualCenterY
                averageKeyWidthPx = button.width.toFloat()
                unitCache = null
            }
        }
    }
}
