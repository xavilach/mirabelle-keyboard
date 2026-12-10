package com.mirabelle.keyboard.engine

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** One bubble of a menu tree: a leaf does something, a node opens [children]. */
data class MenuItem(val id: String, val label: String, val children: List<MenuItem> = emptyList())

/**
 * A menu tree laid out over the keyboard round a key at ([cx], [cy]): each level on an arc of
 * its own radius ([radii]), from straight up to straight right, kept [hitRadius] inside the
 * [width] x [height] keyboard. The finger's position ([move]) highlights the bubble under it
 * and opens that bubble's children; [release] gives the leaf under the finger, if any.
 */
class MenuTracker(
    root: List<MenuItem>,
    private val cx: Float,
    private val cy: Float,
    private val radii: List<Float>,
    private val width: Float,
    private val height: Float,
    private val hitRadius: Float
) {
    class Level(val items: List<MenuItem>, val points: List<Pair<Float, Float>>)

    private val open = ArrayList<Level>()
    val levels: List<Level> get() = open

    /** (level, index) of the bubble under the finger, or null. */
    var highlighted: Pair<Int, Int>? = null
        private set

    init {
        open += level(root, 0)
    }

    private fun level(items: List<MenuItem>, depth: Int): Level {
        val r = radii[minOf(depth, radii.size - 1)]
        val n = items.size
        val points = items.indices.map { i ->
            val deg = if (n == 1) 45.0 else 90.0 - 90.0 * i / (n - 1)
            val a = Math.toRadians(deg)
            val x = (cx + r * cos(a)).toFloat().coerceIn(hitRadius, width - hitRadius)
            val y = (cy - r * sin(a)).toFloat().coerceIn(hitRadius, height - hitRadius)
            x to y
        }
        return Level(items, points)
    }

    /** Follows the finger; true if the highlight or the open levels changed. */
    fun move(x: Float, y: Float): Boolean {
        var hit: Pair<Int, Int>? = null
        var best = hitRadius
        for (l in open.indices.reversed()) {
            open[l].points.forEachIndexed { i, (px, py) ->
                val d = hypot(x - px, y - py)
                if (d <= best) {
                    best = d
                    hit = l to i
                }
            }
            if (hit != null) break
        }
        val found = hit
        if (found == highlighted) return false
        highlighted = found
        if (found != null) {
            val (l, i) = found
            while (open.size > l + 1) open.removeAt(open.size - 1)
            val item = open[l].items[i]
            if (item.children.isNotEmpty()) open += level(item.children, l + 1)
        }
        return true
    }

    /** The leaf under the finger, or null (a node, or no bubble). */
    fun release(): MenuItem? {
        val (l, i) = highlighted ?: return null
        val item = open[l].items[i]
        return item.takeIf { it.children.isEmpty() }
    }
}
