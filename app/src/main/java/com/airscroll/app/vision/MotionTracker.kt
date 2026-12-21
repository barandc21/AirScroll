package com.airscroll.app.vision

import com.airscroll.app.core.GestureCommand
import kotlin.math.abs
import kotlin.math.hypot

/** At 30 ms minimum spacing a 320 ms window has at most 11 samples. */
class MotionTracker {
    private val times = LongArray(16)
    private val xs = FloatArray(16)
    private val ys = FloatArray(16)
    private val scales = FloatArray(16)
    private var size = 0
    private var head = 0
    private var blockedUntil = 0L

    fun lostHand() { size = 0 }

    fun track(
        time: Long, x: Float, y: Float, scale: Float, threshold: Float, cooldown: Long
    ): GestureCommand? {
        if (time < blockedUntil) return null
        val lengths = .55f + .85f * ((threshold - .05f) / .15f).coerceIn(0f, 1f)
        for (offset in 1..size) {
            val i = (head - offset) and 15
            if (time - times[i] > 320L) break
            val dy = y - ys[i]
            val relative = scale > 0f && scales[i] > 0f &&
                abs(dy) > lengths * (scale + scales[i]) * .5f
            if ((abs(dy) > threshold || relative) && abs(dy) > 1.25f * abs(x - xs[i])) {
                lostHand()
                blockedUntil = time + cooldown
                return if (dy < 0f) GestureCommand.SwipeNext else GestureCommand.SwipePrevious
            }
        }
        times[head] = time
        xs[head] = x
        ys[head] = y
        scales[head] = scale
        head = (head + 1) and 15
        if (size < 16) size++
        return null
    }
}

/** Shared gate for pointer, holds, clicks and swipes. */
class HandGate {
    private var count = 0
    private var last = -1L
    private var x = 0f
    private var y = 0f

    fun reset() {
        count = 0
        last = -1L
    }

    fun accept(now: Long, cx: Float, cy: Float, scale: Float): Boolean {
        if (last >= 0 && now - last > 180L) reset()
        if (!cx.isFinite() || !cy.isFinite() || !scale.isFinite() || scale < .065f ||
            (last >= 0 && hypot(cx - x, cy - y) > .35f)) {
            count = 0
            return false
        }
        x = cx
        y = cy
        last = now
        count = minOf(3, count + 1)
        return count == 3
    }
}
