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
 * drawn in green, and the whole path goes to [onSwipe] in window coordinates (the same space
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
                if (!swiping && startsSwipe(loc[0] + downX, loc[1] + downY, loc[0] + ev.x, loc[1] + ev.y)) {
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
                        onSwipe(gesture)
                    }
                    return true
                }
            }
        }
        if (swiping) return true
        return super.dispatchTouchEvent(ev)
    }

    /** The rest of this touch never becomes a swipe (a held letter's accents take it). */
    fun stopTracking() {
        tracking = false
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
