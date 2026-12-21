package com.airscroll.app.vision

import com.airscroll.app.core.GestureCommand
import kotlin.math.abs

class MotionTracker {
    private data class Sample(val time: Long, val x: Float, val y: Float)
    private val history = ArrayDeque<Sample>()
    private var blockedUntil = 0L

    fun lostHand() = history.clear()

    fun track(time: Long, x: Float, y: Float, threshold: Float, cooldown: Long): GestureCommand? {
        if (time < blockedUntil) return null
        while (history.isNotEmpty() && time - history.first().time > 300L) {
            history.removeFirst()
        }
        for (point in history) {
            val dy = y - point.y
            if (abs(dy) > threshold && abs(dy) > 1.8f * abs(x - point.x)) {
                history.clear()
                blockedUntil = time + cooldown
                return if (dy < 0) GestureCommand.SwipeNext else GestureCommand.SwipePrevious
            }
        }
        history.addLast(Sample(time, x, y))
        return null
    }
}
