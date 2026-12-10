package com.mirabelle.keyboard.engine

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuTreeTest {

    private val root = listOf(
        MenuItem("lang", "FR"),
        MenuItem("auto", "auto"),
        MenuItem(
            "options",
            "options",
            listOf(MenuItem("fixes", "fixes"), MenuItem("next", "next words"), MenuItem("app", "settings"))
        ),
        MenuItem("clip", "clip"),
        MenuItem("log", "log on")
    )

    // A keyboard 400 x 300 with the mirabelle key at the bottom left.
    private fun tracker() = MenuTracker(root, cx = 40f, cy = 250f, radii = listOf(70f, 130f), width = 400f, height = 300f, hitRadius = 34f)

    @Test
    fun aTrunkRisesToAForkNearTheMiddle() {
        // Spec: K-15
        val t = tracker()
        val (fx, fy) = t.fork
        assertTrue(fx > 40f && fy < 250f) // up and to the right of the key
        assertEquals(400f * MenuTracker.FORK_X_SHARE, fx, 0.5f)
        assertEquals(t.fork, t.levels[0].from)
        val options = t.levels[0].points[2]
        t.move(options.first, options.second)
        assertEquals(options, t.levels[1].from) // children branch from the opened bubble
    }

    @Test
    fun rootBubblesSpreadEvenlyAndSymmetricallyOnTheCrown() {
        // Spec: K-15
        val t = tracker()
        val (fx, fy) = t.fork
        val points = t.levels[0].points
        assertEquals(5, points.size)
        for ((_, y) in points) assertTrue("above the fork", y < fy)
        for (i in 1 until points.size) assertTrue("left to right", points[i].first > points[i - 1].first)
        assertEquals(fx, points[2].first, 0.5f) // the middle one straight up
        // Mirror pairs: same height, same distance either side of the fork.
        for (i in 0 until 2) {
            val a = points[i]
            val b = points[4 - i]
            assertEquals(a.second, b.second, 0.5f)
            assertEquals(fx - a.first, b.first - fx, 0.5f)
        }
        // Wider than tall.
        assertTrue(fx - points[0].first > fy - points[1].second)
    }

    @Test
    fun slidingOntoANodeOpensItsChildrenAbove() {
        // Spec: K-15
        val t = tracker()
        val (ox, oy) = t.levels[0].points[2]
        assertTrue(t.move(ox, oy))
        assertEquals(2, t.levels.size)
        assertEquals(listOf("fixes", "next", "app"), t.levels[1].items.map { it.id })
        // Up and out: above the opened bubble, left to right, symmetric about it.
        val kids = t.levels[1].points
        for ((_, y) in kids) assertTrue("above", y < oy)
        for (i in 1 until kids.size) assertTrue("left to right", kids[i].first > kids[i - 1].first)
        assertEquals(ox - kids.first().first, kids.last().first - ox, 0.5f)
        assertEquals(kids.first().second, kids.last().second, 0.5f)
        assertEquals(0 to 2, t.highlighted)
    }

    @Test
    fun releasingOnALeafPicksIt() {
        // Spec: K-15
        val t = tracker()
        val (ox, oy) = t.levels[0].points[2]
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
        val (ox, oy) = t.levels[0].points[2]
        t.move(ox, oy)
        assertNull(t.release())
        t.move(390f, 290f)
        assertNull(t.highlighted)
        assertNull(t.release())
    }

    @Test
    fun hoveringAnotherRootItemClosesTheChildren() {
        // Spec: K-15
        val t = tracker()
        val (ox, oy) = t.levels[0].points[2]
        t.move(ox, oy)
        assertEquals(2, t.levels.size)
        val (cx, cy) = t.levels[0].points[3]
        t.move(cx, cy)
        assertEquals(1, t.levels.size)
        assertEquals("clip", t.release()?.id)
        assertFalse(t.move(cx, cy)) // nothing changed
    }

    @Test
    fun bubblesStayInsideTheKeyboard() {
        // Spec: K-15, K-3
        val t = MenuTracker(root, cx = 10f, cy = 190f, radii = listOf(80f, 100f), width = 240f, height = 200f, hitRadius = 30f)
        t.move(t.levels[0].points[2].first, t.levels[0].points[2].second)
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

    @Test
    fun theTreeFitsALowWideKeyboard() {
        // Spec: K-17
        val radii = MenuTracker.fit(height = 200f, inner = 78f, outer = 150f)
        assertTrue(radii[0] < 78f && radii[1] < 150f) // shrunk to the low keyboard
        assertEquals(listOf(78f, 150f), MenuTracker.fit(height = 300f, inner = 78f, outer = 150f))
        val t = MenuTracker(root, cx = 40f, cy = 170f, radii = radii, width = 800f, height = 200f, hitRadius = 30f)
        val (ox, oy) = t.levels[0].points[2]
        t.move(ox, oy)
        for (level in t.levels) {
            for ((x, y) in level.points) {
                assertTrue("x=$x", x in 30f..770f)
                assertTrue("y=$y", y in 30f..170f)
            }
        }
        for ((_, y) in t.levels[1].points) assertTrue("children above", y < oy)
        val root = t.levels[0].points
        assertTrue("the crown widens", root.last().first - root.first().first > 400f)
    }
}
