package com.mirabelle.keyboard

import android.annotation.SuppressLint
import android.os.Handler
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import com.mirabelle.keyboard.engine.SpaceSlide
import com.mirabelle.keyboard.engine.TuningConfig
import kotlin.math.hypot

/**
 * Touch gesture attachments for Backspace, Space, Enter and the mirabelle key.
 * Each listener tracks the active [MotionEvent] pointer ID so a second thumb cannot hijack an
 * in-progress slide or long press.
 */
@SuppressLint("ClickableViewAccessibility")
internal object KeyboardGestures {

    fun attachSymbols(
        btn: View,
        handler: Handler,
        density: Float,
        onTap: (View) -> Unit,
        onHold: () -> Unit,
        onClick: () -> Unit
    ) {
        val slop = SpaceSlide.SLOP_DP * density
        var pointerId = MotionEvent.INVALID_POINTER_ID
        var downX = 0f
        var downY = 0f
        var held = false
        val hold = Runnable {
            held = true
            onHold()
        }
        fun finish(view: View, x: Float, y: Float, commit: Boolean) {
            if (pointerId == MotionEvent.INVALID_POINTER_ID) return
            pointerId = MotionEvent.INVALID_POINTER_ID
            view.isPressed = false
            handler.removeCallbacks(hold)
            if (commit && !held && hypot(x - downX, y - downY) <= slop) onClick()
        }
        btn.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pointerId = event.getPointerId(0)
                    view.isPressed = true
                    downX = event.x
                    downY = event.y
                    held = false
                    onTap(view)
                    handler.postDelayed(hold, TuningConfig.LONG_PRESS_MS)
                }
                MotionEvent.ACTION_MOVE -> {
                    val idx = event.findPointerIndex(pointerId)
                    if (idx >= 0 && hypot(event.getX(idx) - downX, event.getY(idx) - downY) > slop) {
                        handler.removeCallbacks(hold)
                    }
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val idx = event.actionIndex
                    if (event.getPointerId(idx) == pointerId) finish(view, event.getX(idx), event.getY(idx), commit = true)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val idx = event.findPointerIndex(pointerId).takeIf { it >= 0 } ?: 0
                    finish(view, event.getX(idx), event.getY(idx), commit = event.actionMasked == MotionEvent.ACTION_UP)
                }
            }
            true
        }
    }

    fun attachSpace(
        btn: Button,
        density: Float,
        onTap: (View) -> Unit,
        canSlide: (right: Boolean) -> Boolean = { true },
        onSlideStart: () -> Unit,
        onStep: (right: Boolean) -> Unit,
        onSlideEnd: (moved: Int) -> Unit,
        onReleaseTap: (view: View, downX: Float, downY: Float) -> Unit
    ) {
        var pointerId = MotionEvent.INVALID_POINTER_ID
        var downX = 0f
        var downY = 0f
        var moved = 0
        var slid = false
        var canSlideRight: Boolean? = null
        var canSlideLeft: Boolean? = null
        fun finish(view: View, commit: Boolean) {
            if (pointerId == MotionEvent.INVALID_POINTER_ID) return
            pointerId = MotionEvent.INVALID_POINTER_ID
            view.isPressed = false
            if (!commit) return
            if (slid) onSlideEnd(moved) else onReleaseTap(view, downX, downY)
        }
        btn.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pointerId = event.getPointerId(0)
                    view.isPressed = true
                    downX = event.x
                    downY = event.y
                    moved = 0
                    slid = false
                    canSlideRight = null
                    canSlideLeft = null
                    onTap(view)
                }
                MotionEvent.ACTION_MOVE -> {
                    val idx = event.findPointerIndex(pointerId)
                    if (idx >= 0) {
                        val target = SpaceSlide.chars(event.getX(idx) - downX, density)
                        if (target != 0 && !slid) {
                            val right = target > 0
                            val allowed = if (right) {
                                canSlideRight ?: canSlide(true).also { canSlideRight = it }
                            } else {
                                canSlideLeft ?: canSlide(false).also { canSlideLeft = it }
                            }
                            if (!allowed) return@setOnTouchListener true
                            slid = true
                            onSlideStart()
                        }
                        if (slid) {
                            while (moved != target) {
                                val right = target > moved
                                onStep(right)
                                moved += if (right) 1 else -1
                                onTap(view)
                            }
                        }
                    }
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (event.getPointerId(event.actionIndex) == pointerId) finish(view, commit = true)
                }
                MotionEvent.ACTION_UP -> finish(view, commit = true)
                MotionEvent.ACTION_CANCEL -> finish(view, commit = false)
            }
            true
        }
    }

    fun attachEnter(
        btn: Button,
        handler: Handler,
        onTap: (View) -> Unit,
        onHoldStart: (downX: Float) -> Boolean,
        onMove: (view: View, x: Float, y: Float) -> Unit,
        onHoldEnd: (commit: Boolean) -> Unit,
        onReleaseTap: () -> Unit
    ) {
        var pointerId = MotionEvent.INVALID_POINTER_ID
        var downX = 0f
        var holding = false
        val hold = Runnable { holding = onHoldStart(downX) }
        fun finish(view: View, commit: Boolean) {
            if (pointerId == MotionEvent.INVALID_POINTER_ID) return
            pointerId = MotionEvent.INVALID_POINTER_ID
            view.isPressed = false
            handler.removeCallbacks(hold)
            if (holding) {
                holding = false
                onHoldEnd(commit)
            } else if (commit) {
                onReleaseTap()
            }
        }
        btn.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pointerId = event.getPointerId(0)
                    view.isPressed = true
                    downX = event.x
                    holding = false
                    onTap(view)
                    handler.postDelayed(hold, TuningConfig.LONG_PRESS_MS)
                }
                MotionEvent.ACTION_MOVE -> {
                    val idx = event.findPointerIndex(pointerId)
                    if (holding && idx >= 0) onMove(view, event.getX(idx), event.getY(idx))
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (event.getPointerId(event.actionIndex) == pointerId) finish(view, commit = true)
                }
                MotionEvent.ACTION_UP -> finish(view, commit = true)
                MotionEvent.ACTION_CANCEL -> finish(view, commit = false)
            }
            true
        }
    }

    fun attachBackspace(
        btn: Button,
        density: Float,
        stepDp: Float,
        onTap: (View) -> Unit,
        onDown: (Button) -> Unit,
        onStopRepeat: () -> Unit,
        onSwipeStart: () -> Int?,
        onSwipeSelect: (count: Int) -> Unit,
        onSwipeEnd: (commit: Boolean) -> Unit
    ) {
        val slop = SpaceSlide.SLOP_DP * density
        val step = stepDp * density
        var pointerId = MotionEvent.INVALID_POINTER_ID
        var downX = 0f
        var swiping = false
        var maxWords = 0
        var selected = 0
        fun finish(view: View, commit: Boolean) {
            if (pointerId == MotionEvent.INVALID_POINTER_ID) return
            pointerId = MotionEvent.INVALID_POINTER_ID
            view.isPressed = false
            onStopRepeat()
            if (swiping) {
                swiping = false
                onSwipeEnd(commit && selected > 0)
            }
        }
        btn.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pointerId = event.getPointerId(0)
                    view.isPressed = true
                    downX = event.x
                    swiping = false
                    selected = 0
                    onTap(view)
                    onDown(btn)
                }
                MotionEvent.ACTION_MOVE -> {
                    val idx = event.findPointerIndex(pointerId)
                    if (idx >= 0) {
                        val dx = downX - event.getX(idx)
                        if (!swiping && dx > slop) {
                            val total = onSwipeStart()
                            if (total != null) {
                                swiping = true
                                maxWords = total
                            }
                        }
                        if (swiping) {
                            val n = if (dx <= slop) 0 else minOf(maxWords, ((dx - slop) / step).toInt() + 1)
                            if (n != selected) {
                                selected = n
                                onSwipeSelect(n)
                                onTap(view)
                            }
                        }
                    }
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (event.getPointerId(event.actionIndex) == pointerId) finish(view, commit = true)
                }
                MotionEvent.ACTION_UP -> finish(view, commit = true)
                MotionEvent.ACTION_CANCEL -> finish(view, commit = false)
            }
            true
        }
    }
}
