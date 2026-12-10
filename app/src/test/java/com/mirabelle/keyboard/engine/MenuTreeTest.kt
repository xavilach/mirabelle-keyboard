package com.mirabelle.keyboard.engine

import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuTreeTest {

    private val root = listOf(
        MenuItem("lang", "FR"),
        MenuItem("clip", "clip"),
        MenuItem("log", "log on"),
        MenuItem(
            "options",
            "options",
            listOf(MenuItem("fixes", "fixes"), MenuItem("next", "next words"), MenuItem("app", "settings"))
        )
    )

    // A keyboard 400 x 300 with the mirabelle key at the bottom left.
    private fun tracker() = MenuTracker(root, cx = 40f, cy = 250f, radii = listOf(110f, 220f), width = 400f, height = 300f, hitRadius = 34f)

    @Test
    fun rootGrowsUpAndToTheRightOnAnArc() {
        // Spec: K-15
        val t = tracker()
        assertEquals(1, t.levels.size)
        val points = t.levels[0].points
        assertEquals(4, points.size)
        for ((x, y) in points) {
            assertEquals(110f, hypot(x - 40f, y - 250f), 0.5f)
            assertTrue("up", y < 250f)
            assertTrue("right", x > 40f)
        }
        assertTrue(points.first().second < points.last().second) // first nearest straight up
        assertTrue(points.first().first < points.last().first) // last nearest straight right
    }

    @Test
    fun aTrunkLeadsToAForkAndBranchesStartThere() {
        // Spec: K-15
        val t = tracker()
        val (fx, fy) = t.fork
        assertTrue(fx > 40f && fy < 250f) // up and to the right of the key
        assertTrue(hypot(fx - 40f, fy - 250f) < 110f) // below the bubbles
        assertEquals(t.fork, t.levels[0].from)
        val options = t.levels[0].points[3]
        t.move(options.first, options.second)
        assertEquals(options, t.levels[1].from) // children branch from the opened bubble
    }

    @Test
    fun slidingOntoANodeOpensItsChildrenFurtherOut() {
        // Spec: K-15
        val t = tracker()
        val (ox, oy) = t.levels[0].points[3]
        assertTrue(t.move(ox, oy))
        assertEquals(2, t.levels.size)
        assertEquals(listOf("fixes", "next", "app"), t.levels[1].items.map { it.id })
        for ((x, y) in t.levels[1].points) assertTrue(hypot(x - 40f, y - 250f) > 150f)
        assertEquals(0 to 3, t.highlighted)
    }

    @Test
    fun releasingOnALeafPicksIt() {
        // Spec: K-15
        val t = tracker()
        val (ox, oy) = t.levels[0].points[3]
        t.move(ox, oy)
        val (ax, ay) = t.levels[1].points[2]
        t.move(ax + 10f, ay - 10f)
        assertEquals("app", t.release()?.id)

        val u = tracker()
        val (lx, ly) = u.levels[0].points[0]
        u.move(lx, ly)
        assertEquals("lang", u.release()?.id)
    }

    @Test
    fun releasingOnANodeOrNowherePicksNothing() {
        // Spec: K-15
        val t = tracker()
        assertNull(t.release())
        val (ox, oy) = t.levels[0].points[3]
        t.move(ox, oy)
        assertNull(t.release())
        t.move(390f, 10f)
        assertNull(t.highlighted)
        assertNull(t.release())
    }

    @Test
    fun hoveringAnotherRootItemClosesTheChildren() {
        // Spec: K-15
        val t = tracker()
        val (ox, oy) = t.levels[0].points[3]
        t.move(ox, oy)
        assertEquals(2, t.levels.size)
        val (cx, cy) = t.levels[0].points[1]
        t.move(cx, cy)
        assertEquals(1, t.levels.size)
        assertEquals("clip", t.release()?.id)
        assertFalse(t.move(cx, cy)) // nothing changed
    }

    @Test
    fun bubblesStayInsideTheKeyboard() {
        // Spec: K-15, K-3
        val t = MenuTracker(root, cx = 10f, cy = 190f, radii = listOf(110f, 260f), width = 240f, height = 200f, hitRadius = 30f)
        t.move(t.levels[0].points[3].first, t.levels[0].points[3].second)
        for (level in t.levels) {
            for ((x, y) in level.points) {
                assertTrue("x=$x", x in 30f..210f)
                assertTrue("y=$y", y in 30f..170f)
            }
        }
        val pts = t.levels[1].points
        for (i in 1 until pts.size) {
            assertTrue(abs(pts[i].first - pts[i - 1].first) + abs(pts[i].second - pts[i - 1].second) > 1f)
        }
    }

    @Test
    fun grownBubblesAreFullSizeSoTheirLabelsShow() {
        // Spec: K-15
        for (root in listOf(true, false)) {
            assertEquals(1f, MenuTracker.bubbleScale(1f, root))
            assertEquals(0f, MenuTracker.bubbleScale(0f, root))
            assertTrue(MenuTracker.bubbleScale(0.9f, root) in 0f..1f)
        }
        assertEquals(0f, MenuTracker.branchProgress(MenuTracker.TRUNK_SHARE, root = true))
        assertEquals(1f, MenuTracker.branchProgress(1f, root = true))
    }

    private val accents = "éèêë".map { MenuItem(it.toString(), it.toString()) }

    private fun accentTracker(cx: Float, cy: Float): MenuTracker {
        val (from, to) = MenuTracker.accentArc(cy, 80f, 24f)
        return MenuTracker(accents, cx, cy, listOf(80f), 400f, 300f, 24f, from, to)
    }

    @Test
    fun accentsFanBelowATopRowKey() {
        // Spec: K-6
        val t = accentTracker(200f, 25f)
        val points = t.levels[0].points
        assertEquals(4, points.size)
        for ((_, y) in points) assertTrue("below", y > 25f)
        for (i in 1 until points.size) assertTrue("left to right", points[i].first > points[i - 1].first)
        assertTrue(t.fork.second > 25f)
    }

    @Test
    fun accentsFanAboveWhenThereIsRoom() {
        // Spec: K-6
        val t = accentTracker(200f, 200f)
        for ((_, y) in t.levels[0].points) assertTrue("above", y < 200f)
        assertTrue(t.fork.second < 200f)
    }

    @Test
    fun slidingOntoAnAccentPicksIt() {
        // Spec: K-6
        val t = accentTracker(200f, 25f)
        val (x, y) = t.levels[0].points[1]
        assertTrue(t.move(x, y))
        assertEquals("è", t.release()?.label)
        t.move(200f, 25f)
        assertNull(t.release())
    }
}
