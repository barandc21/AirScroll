package com.airscroll.app.vision

import com.airscroll.app.core.GestureCommand
import kotlin.math.abs
import kotlin.math.hypot

/** Fixed storage for a 320 ms window, including high-refresh camera streams. */
class MotionTracker {
    private val times = LongArray(128)
    private val xs = FloatArray(128)
    private val ys = FloatArray(128)
    private val scales = FloatArray(128)
    private var size = 0
    private var head = 0
    private var blockedUntil = 0L

    fun lostHand() { size = 0 }

    fun track(
        time: Long, x: Float, y: Float, scale: Float, threshold: Float, cooldown: Long,
        twoFinger: Boolean = false
    ): GestureCommand? {
        if (time < blockedUntil) return null
        val lengths = .55f + .85f * ((threshold - .05f) / .15f).coerceIn(0f, 1f)
        for (offset in 1..size) {
            val i = (head - offset) and 127
            if (time - times[i] > 320L) break
            val dy = y - ys[i]
            val relative = scale > 0f && scales[i] > 0f &&
                abs(dy) > lengths * (scale + scales[i]) * .5f
            val travel = abs(dy)
            val dt = time - times[i]
            val fastScroll = twoFinger && dt > 0 &&
                travel > minOf(threshold, .38f * scale) &&
                travel * 1000f > 1.5f * scale * dt
            val enough = if (twoFinger) fastScroll else travel > threshold || relative
            if (enough && travel > 1.15f * abs(x - xs[i])) {
                lostHand()
                blockedUntil = time + cooldown
                return if (dy < 0f) GestureCommand.SwipeNext else GestureCommand.SwipePrevious
            }
        }
        times[head] = time
        xs[head] = x
        ys[head] = y
        scales[head] = scale
        head = (head + 1) and 127
        if (size < times.size) size++
        return null
    }
}

/** Shared gate for pointer, holds, clicks and swipes. */
class HandGate {
    private var last = -1L
    private var x = 0f
    private var y = 0f
    private var pending = false
    private var candidateX = 0f
    private var candidateY = 0f
    var tracking = false
        private set
    var discontinuity = false
        private set

    fun reset() {
        last = -1L
        tracking = false
        pending = false
    }

    fun accept(now: Long, cx: Float, cy: Float, scale: Float): Boolean {
        discontinuity = last >= 0 && now - last > 300L
        if (discontinuity) reset()
        if (!cx.isFinite() || !cy.isFinite() || !scale.isFinite() || scale < .050f) {
            pending = false
            if (!tracking) reset()
            return false
        }
        if (last >= 0 && hypot(cx - x, cy - y) > .55f) {
            if (!pending || hypot(cx - candidateX, cy - candidateY) > .12f) {
                candidateX = cx
                candidateY = cy
                pending = true
                return false
            }
            // The second nearby sample confirms relocation. Never swipe across the jump.
            discontinuity = true
        }
        pending = false
        tracking = last >= 0
        last = now
        x = cx
        y = cy
        return tracking
    }
}
