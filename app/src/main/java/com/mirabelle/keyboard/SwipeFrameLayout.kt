package com.mirabelle.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * The letter area: taps go to the keys as usual; a slide that starts on a letter becomes a
 * swipe when [startsSwipe] says so (K-2, `SwipeStart`). From then on the keys get no more of that touch
 * (the pressed key is cancelled, [onSwipeStart] takes its letter back), the finger trail is
 * drawn in gold, and the whole path goes to [onSwipe] in window coordinates (the same space
 * as the key rectangles). A second finger (two-thumb typing) never starts a swipe.
 */
class SwipeFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var canSwipe: (wx: Float, wy: Float) -> Boolean = { _, _ -> false }
    var onSwipeStart: () -> Unit = {}
    var onSwipe: (points: List<Pair<Float, Float>>) -> Unit = {}

    /** Down point and current point, in window coordinates: does this slide become a swipe? */
    var startsSwipe: (downWx: Float, downWy: Float, wx: Float, wy: Float) -> Boolean = { _, _, _, _ -> false }

    private val points = ArrayList<Pair<Float, Float>>()
    private val trail = Path()
    private val loc = IntArray(2)
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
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
        getLocationInWindow(loc)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                points.clear()
                trail.reset()
                swiping = false
                activePointerId = ev.getPointerId(0)
                downX = ev.x
                downY = ev.y
                tracking = canSwipe(loc[0] + downX, loc[1] + downY)
                if (tracking) {
                    points.add((loc[0] + downX) to (loc[1] + downY))
                    trail.moveTo(downX, downY)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (!swiping) {
                tracking = false
                activePointerId = MotionEvent.INVALID_POINTER_ID
            }
            MotionEvent.ACTION_MOVE -> if (tracking) {
                val idx = ev.findPointerIndex(activePointerId)
                if (idx >= 0) {
                    val x = ev.getX(idx)
                    val y = ev.getY(idx)
                    for (h in 0 until ev.historySize) add(loc, ev.getHistoricalX(idx, h), ev.getHistoricalY(idx, h))
                    add(loc, x, y)
                    if (!swiping && startsSwipe(loc[0] + downX, loc[1] + downY, loc[0] + x, loc[1] + y)) {
                        swiping = true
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
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val liftedId = ev.getPointerId(ev.actionIndex)
                if (liftedId == activePointerId && finishGesture(commit = true)) return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (finishGesture(commit = ev.actionMasked == MotionEvent.ACTION_UP)) return true
            }
        }
        if (swiping) return true
        return super.dispatchTouchEvent(ev)
    }

    private fun finishGesture(commit: Boolean): Boolean {
        val wasSwiping = swiping
        val gesture = if (wasSwiping && commit) ArrayList(points) else null
        activePointerId = MotionEvent.INVALID_POINTER_ID
        tracking = false
        swiping = false
        points.clear()
        trail.reset()
        if (wasSwiping) {
            invalidate()
            if (gesture != null) onSwipe(gesture)
            return true
        }
        return false
    }

    /** The rest of this touch never becomes a swipe (a held letter's accents take it). */
    fun stopTracking() {
        activePointerId = MotionEvent.INVALID_POINTER_ID
        tracking = false
        if (swiping) {
            swiping = false
            invalidate()
        }
        points.clear()
        trail.reset()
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
