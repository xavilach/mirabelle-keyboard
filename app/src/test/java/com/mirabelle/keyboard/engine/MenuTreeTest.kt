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
    fun rootSitsOnAnArcFromStraightUpToStraightRight() {
        // Spec: K-15
        val t = tracker()
        assertEquals(1, t.levels.size)
        val points = t.levels[0].points
        assertEquals(4, points.size)
        for ((x, y) in points) assertEquals(110f, hypot(x - 40f, y - 250f), 0.5f)
        assertEquals(40f, points.first().first, 0.5f) // straight up
        assertEquals(250f, points.last().second, 0.5f) // straight right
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
}
