package com.mirabelle.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The letter area: taps go to the keys as usual; a slide that starts on a letter and moves
 * more than [swipeSlopPx] becomes a swipe. From then on the keys get no more of that touch
 * (the pressed key is cancelled, [onSwipeStart] takes its letter back), the finger trail is
 * drawn in green, and the whole path goes to [onSwipe] in window coordinates (the same space
 * as the key rectangles). A second finger (two-thumb typing) never starts a swipe.
 *
 * A short, straight slide upwards (up, up-left or up-right, no longer than [flickMaxPx]) is a
 * flick instead: [onFlick] gets the window point where it started, and [onSwipe] is not called.
 */
class SwipeFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var canSwipe: (wx: Float, wy: Float) -> Boolean = { _, _ -> false }
    var onSwipeStart: () -> Unit = {}
    var onSwipe: (points: List<Pair<Float, Float>>) -> Unit = {}
    var swipeSlopPx: Float = 60f
    var onFlick: (wx: Float, wy: Float) -> Unit = { _, _ -> }
    var flickMaxPx: Float = 200f

    private val points = ArrayList<Pair<Float, Float>>()
    private val trail = Path()
    private var tracking = false
    private var swiping = false
    private var downX = 0f
    private var downY = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = context.getColor(R.color.kb_accent)
        alpha = 170
    }

    init {
        setWillNotDraw(false)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val loc = IntArray(2)
        getLocationInWindow(loc)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                points.clear()
                trail.reset()
                swiping = false
                downX = ev.x
                downY = ev.y
                tracking = canSwipe(loc[0] + ev.x, loc[1] + ev.y)
                if (tracking) {
                    points.add((loc[0] + ev.x) to (loc[1] + ev.y))
                    trail.moveTo(ev.x, ev.y)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (!swiping) tracking = false
            MotionEvent.ACTION_MOVE -> if (tracking) {
                for (h in 0 until ev.historySize) add(loc, ev.getHistoricalX(h), ev.getHistoricalY(h))
                add(loc, ev.x, ev.y)
                if (!swiping && hypot(ev.x - downX, ev.y - downY) > swipeSlopPx) {
                    swiping = true
                    // The keys stop getting this touch: the pressed key is released without typing more.
                    val cancel = MotionEvent.obtain(ev)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    onSwipeStart()
                }
                if (swiping) {
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasSwiping = swiping
                val gesture = ArrayList(points)
                tracking = false
                swiping = false
                points.clear()
                trail.reset()
                if (wasSwiping) {
                    invalidate()
                    if (ev.actionMasked == MotionEvent.ACTION_UP) {
                        if (isFlick(gesture)) onFlick(gesture[0].first, gesture[0].second) else onSwipe(gesture)
                    }
                    return true
                }
            }
        }
        if (swiping) return true
        return super.dispatchTouchEvent(ev)
    }

    /** Ends above where it started, within 50° of straight up, never dips below the start, and is short. */
    private fun isFlick(gesture: List<Pair<Float, Float>>): Boolean {
        if (gesture.size < 2) return false
        val (x0, y0) = gesture[0]
        val (x1, y1) = gesture.last()
        val dx = x1 - x0
        val dy = y0 - y1
        if (dy <= 0f || abs(dx) > dy * 1.2f || hypot(dx, dy) > flickMaxPx) return false
        val sag = swipeSlopPx / 3
        return gesture.all { (x, y) -> y <= y0 + sag && hypot(x - x0, y0 - y) <= flickMaxPx * 1.2f }
    }

    private fun add(loc: IntArray, x: Float, y: Float) {
        points.add((loc[0] + x) to (loc[1] + y))
        trail.lineTo(x, y)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (swiping) canvas.drawPath(trail, paint)
    }
}
