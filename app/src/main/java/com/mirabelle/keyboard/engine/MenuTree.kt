package com.mirabelle.keyboard.engine

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** One bubble of a menu tree: a leaf does something, a node opens [children]. */
data class MenuItem(val id: String, val label: String, val children: List<MenuItem> = emptyList())

/**
 * A menu tree that grows from a key at ([cx], [cy]), only upwards and sideways: a trunk up and
 * to the right to [fork] (at [FORK_X_SHARE] of the [width], [TRUNK_RISE] × the first radius
 * above the key, and low enough for the outer crown to fit above it), then a crown: the root's
 * bubbles spread evenly from [CROWN_FROM_DEG] to [CROWN_TO_DEG] on an arc around the fork,
 * [radii] high and [CROWN_WIDTH] × as wide (wider still on a keyboard wider than [CROWN_ASPECT] × its height). An opened bubble's children sit on the next, outer
 * arc, [CHILD_STEP_DEG] apart and symmetric about that bubble's direction from the fork; their
 * branches start at that bubble. Bubbles are kept [hitRadius] inside the [width] x [height]
 * keyboard. The finger's position ([move]) highlights the bubble under it and opens that
 * bubble's children; [release] gives the leaf under the finger, if any.
 */
class MenuTracker(
    root: List<MenuItem>,
    val cx: Float,
    val cy: Float,
    private val radii: List<Float>,
    private val width: Float,
    private val height: Float,
    private val hitRadius: Float
) {
    /** One level: its items, where their bubbles sit, and where their branches start. */
    class Level(val items: List<MenuItem>, val points: List<Pair<Float, Float>>, val from: Pair<Float, Float>)

    /** Where the trunk forks into the root's branches. */
    val fork: Pair<Float, Float> = run {
        val r = radii.first()
        val x = maxOf(width * FORK_X_SHARE, cx + r / 2)
        val y = maxOf(cy - r * TRUNK_RISE, hitRadius + radii.last())
        x to y
    }

    /** How much wider the crown is drawn on a wide, low keyboard (landscape). */
    private val stretch = maxOf(1f, width / (height * CROWN_ASPECT))

    private val open = ArrayList<Level>()
    val levels: List<Level> get() = open

    /** The angle (degrees around the fork) of each open level's bubbles. */
    private val angles = ArrayList<List<Double>>()

    /** (level, index) of the bubble under the finger, or null. */
    var highlighted: Pair<Int, Int>? = null
        private set

    init {
        val n = root.size
        val degs = root.indices.map { i ->
            if (n == 1) (CROWN_FROM_DEG + CROWN_TO_DEG) / 2 else CROWN_FROM_DEG - (CROWN_FROM_DEG - CROWN_TO_DEG) * i / (n - 1)
        }
        open += level(root, degs, 0, fork)
    }

    private fun level(items: List<MenuItem>, degs: List<Double>, depth: Int, from: Pair<Float, Float>): Level {
        val r = radii[minOf(depth, radii.size - 1)]
        val (fx, fy) = fork
        val points = degs.map { deg ->
            val a = Math.toRadians(deg)
            val x = (fx + r * CROWN_WIDTH * stretch * cos(a)).toFloat().coerceIn(hitRadius, width - hitRadius)
            val y = (fy - r * sin(a)).toFloat().coerceIn(hitRadius, height - hitRadius)
            x to y
        }
        angles += degs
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
            while (open.size > l + 1) {
                open.removeAt(open.size - 1)
                angles.removeAt(angles.size - 1)
            }
            val item = open[l].items[i]
            if (item.children.isNotEmpty()) {
                val centre = angles[l][i]
                val n = item.children.size
                val degs = item.children.indices.map { k -> centre + CHILD_STEP_DEG * ((n - 1) / 2.0 - k) }
                open += level(item.children, degs, l + 1, open[l].points[i])
            }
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
        /** The crown: the root's bubbles from left to right, in degrees around the fork (90 = straight up). */
        const val CROWN_FROM_DEG = 165.0
        const val CROWN_TO_DEG = 15.0

        /** How much wider than tall the crown is. */
        const val CROWN_WIDTH = 1.9

        /** Where the fork is across the keyboard, as a share of its width. */
        const val FORK_X_SHARE = 0.5f

        /** How far above the key the fork is, in crown radii. */
        const val TRUNK_RISE = 0.5f

        /** A keyboard wider than this × its height gets a wider crown. */
        const val CROWN_ASPECT = 1.45f

        /** The crowns' radii on a keyboard [height] high: at most [INNER_SHARE] and [OUTER_SHARE] of it. */
        const val INNER_SHARE = 0.27f
        const val OUTER_SHARE = 0.52f

        /** [inner] and [outer] radii, shrunk to fit a keyboard [height] high (K-17). */
        fun fit(height: Float, inner: Float, outer: Float): List<Float> =
            listOf(minOf(inner, height * INNER_SHARE), minOf(outer, height * OUTER_SHARE))

        /** Children's spacing on the outer crown, in degrees. */
        const val CHILD_STEP_DEG = 32.0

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
