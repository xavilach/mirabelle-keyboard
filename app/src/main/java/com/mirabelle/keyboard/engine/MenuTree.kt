package com.mirabelle.keyboard.engine

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** One bubble of a menu tree: a leaf does something, a node opens [children]. */
data class MenuItem(val id: String, val label: String, val children: List<MenuItem> = emptyList())

/**
 * A menu tree that grows from a key at ([cx], [cy]): a trunk to [fork], then branches to each
 * level's bubbles, on an arc of the level's own radius ([radii]) from [fromDeg] to [toDeg]
 * (up and to the right by default; [accentArc] for a letter's accents), kept [hitRadius] inside the [width] x [height] keyboard. Root
 * branches start at the fork; an opened bubble's children branch from that bubble. The finger's position ([move]) highlights the bubble under it
 * and opens that bubble's children; [release] gives the leaf under the finger, if any.
 */
class MenuTracker(
    root: List<MenuItem>,
    val cx: Float,
    val cy: Float,
    private val radii: List<Float>,
    private val width: Float,
    private val height: Float,
    private val hitRadius: Float,
    private val fromDeg: Double = FROM_DEG,
    private val toDeg: Double = TO_DEG
) {
    /** One level: its items, where their bubbles sit, and where their branches start. */
    class Level(val items: List<MenuItem>, val points: List<Pair<Float, Float>>, val from: Pair<Float, Float>)

    /** Where the trunk forks into the root's branches. */
    val fork: Pair<Float, Float> = run {
        val a = Math.toRadians((fromDeg + toDeg) / 2)
        val r = radii.first() * FORK_SHARE
        (cx + r * cos(a)).toFloat() to (cy - r * sin(a)).toFloat()
    }

    private val open = ArrayList<Level>()
    val levels: List<Level> get() = open

    /** (level, index) of the bubble under the finger, or null. */
    var highlighted: Pair<Int, Int>? = null
        private set

    init {
        open += level(root, 0, fork)
    }

    private fun level(items: List<MenuItem>, depth: Int, from: Pair<Float, Float>): Level {
        val r = radii[minOf(depth, radii.size - 1)]
        val n = items.size
        val points = items.indices.map { i ->
            val deg = if (n == 1) (fromDeg + toDeg) / 2 else fromDeg - (fromDeg - toDeg) * i / (n - 1)
            val a = Math.toRadians(deg)
            val x = (cx + r * cos(a)).toFloat().coerceIn(hitRadius, width - hitRadius)
            val y = (cy - r * sin(a)).toFloat().coerceIn(hitRadius, height - hitRadius)
            x to y
        }
        return Level(items, points, from)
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
            if (item.children.isNotEmpty()) open += level(item.children, l + 1, open[l].points[i])
        }
        return true
    }

    /** The leaf under the finger, or null (a node, or no bubble). */
    fun release(): MenuItem? {
        val (l, i) = highlighted ?: return null
        val item = open[l].items[i]
        return item.takeIf { it.children.isEmpty() }
    }

    companion object {
        /** The arc each level's bubbles sit on, in degrees from the key (90 = straight up). */
        const val FROM_DEG = 80.0
        const val TO_DEG = 10.0

        /** A letter's accents: fanned above the key when [radius] fits above it, else below. */
        fun accentArc(cy: Float, radius: Float, hitRadius: Float): Pair<Double, Double> =
            if (cy - radius >= hitRadius) ACCENT_UP else ACCENT_DOWN

        /** Accent fans, left to right, above and below the key. */
        val ACCENT_UP = 150.0 to 30.0
        val ACCENT_DOWN = -150.0 to -30.0

        /** How far out the trunk forks, as a share of the root's radius. */
        const val FORK_SHARE = 0.4

        /** Share of the root's growing time spent on the trunk. */
        const val TRUNK_SHARE = 0.35f

        /** How far a level's branches have grown when the level as a whole is at [p] (0..1). */
        fun branchProgress(p: Float, root: Boolean): Float =
            if (root) ((p - TRUNK_SHARE) / (1f - TRUNK_SHARE)).coerceIn(0f, 1f) else p.coerceIn(0f, 1f)

        /**
         * A bubble's size (0..1) at level progress [p]: it grows over the last 40% of its branch.
         * Exactly 1 once grown, so the label, drawn at full size only, always shows.
         */
        fun bubbleScale(p: Float, root: Boolean): Float {
            val shown = branchProgress(p, root)
            val s = ((shown - 0.6f) / 0.4f).coerceIn(0f, 1f)
            return if (s > 0.98f) 1f else s
        }
    }
}
