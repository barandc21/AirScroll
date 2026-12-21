package com.airscroll.app.vision

import com.airscroll.app.core.GestureCommand
import kotlin.math.abs

class MotionTracker {
    private data class Sample(val time: Long, val x: Float, val y: Float, val scale: Float)
    private val history = ArrayDeque<Sample>()
    private var blockedUntil = 0L

    fun lostHand() = history.clear()

    fun track(
        time: Long, x: Float, y: Float, scale: Float, threshold: Float, cooldown: Long
    ): GestureCommand? {
        if (time < blockedUntil) return null
        while (history.isNotEmpty() && time - history.first().time > 420L) {
            history.removeFirst()
        }
        val palmLengths = 0.55f + 0.85f * ((threshold - 0.05f) / 0.15f).coerceIn(0f, 1f)
        for (point in history) {
            val dy = y - point.y
            // Average both endpoints to damp scale jitter. Degenerate palms use screen travel only.
            val relative = scale > 0f && point.scale > 0f &&
                abs(dy) > palmLengths * (scale + point.scale) / 2f
            if ((abs(dy) > threshold || relative) && abs(dy) > 1.15f * abs(x - point.x)) {
                history.clear()
                blockedUntil = time + cooldown
                return if (dy < 0) GestureCommand.SwipeNext else GestureCommand.SwipePrevious
            }
        }
        history.addLast(Sample(time, x, y, scale))
        return null
    }
}
