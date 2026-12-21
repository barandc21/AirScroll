package com.airscroll.app.vision

import com.airscroll.app.core.GestureCommand
import com.airscroll.app.core.Hold
import kotlin.math.hypot

class CursorGestureEngine {
    private val horizontal = OneEuroFilter()
    private val vertical = OneEuroFilter()
    private val motion = MotionTracker()
    var x = .5f
        private set
    var y = .5f
        private set
    var hold = Hold.NONE
        private set
    var progress = 0f
        private set
    var sleeping = false
        private set
    private var holdStart = 0L
    private var originX = 0f
    private var originY = 0f
    private var fired = false
    private var pinchStart = -1L
    private var longSent = false
    private var initialized = false
    private var armed = false

    fun wake() { sleeping = false }

    fun reset(keepLatch: Boolean = false) {
        motion.lostHand()
        horizontal.reset()
        vertical.reset()
        initialized = false
        armed = false
        pinchStart = -1
        if (!keepLatch || !fired) cancelHold()
    }

    private fun cancelHold() {
        hold = Hold.NONE
        fired = false
        progress = 0f
    }

    private fun charge(now: Long, pose: Hold, cx: Float, cy: Float): GestureCommand? {
        // Do not repeat a hold while the same pose is visible.
        if (fired && (pose == hold || (pose == Hold.SLEEP && hold == Hold.WAKE) ||
                (pose == Hold.WAKE && hold == Hold.SLEEP))) return null
        if (pose != hold || hypot(cx - originX, cy - originY) > .045f) {
            hold = pose
            originX = cx
            originY = cy
            holdStart = now
            fired = false
        }
        val duration = when (pose) {
            Hold.BACK -> 700
            Hold.HOME -> 800
            else -> 1100
        }
        progress = ((now - holdStart).toFloat() / duration).coerceIn(0f, 1f)
        if (progress < 1f) return null
        fired = true
        return when (pose) {
            Hold.BACK -> GestureCommand.GlobalBack
            Hold.HOME -> GestureCommand.GlobalHome
            else -> {
                sleeping = !sleeping
                GestureCommand.ToggleSleep
            }
        }
    }

    private fun map(value: Float) = ((value - .16f) / .68f).coerceIn(0f, 1f)

    // Bits 0..3 denote index through pinky extended. Bit 4 is the thumb.
    fun update(
        now: Long, tipX: Float, tipY: Float, cx: Float, cy: Float, scale: Float,
        pinch: Float, fingers: Int, cursor: Boolean = true, invertX: Boolean = false,
        smoothing: Float = 50f, allowSleep: Boolean = true,
        threshold: Float = .09f, cooldown: Long = 1300L
    ): GestureCommand? {
        if (!allowSleep) sleeping = false
        val digits = fingers and 15
        // An index finger flexes as it meets the thumb. Preserve the pre-pinch
        // anchor even when the extension classifier temporarily reports a fist.
        val pinching = cursor && !sleeping && (pinchStart >= 0 || armed && pinch < .55f)
        val open = allowSleep && fingers == 31 && !pinching
        val pose = when {
            open -> if (sleeping) Hold.WAKE else Hold.SLEEP
            !cursor || sleeping || pinching -> Hold.NONE
            digits == 0 -> Hold.BACK
            digits == 7 -> Hold.HOME
            else -> Hold.NONE
        }
        if (pose == Hold.NONE) cancelHold()
        if (sleeping || !cursor || pose != Hold.NONE || (digits == 3 && !pinching)) {
            pinchStart = -1
            armed = false
            if (pose != Hold.NONE) {
                val action = charge(now, pose, cx, cy)
                if (action != null) {
                    motion.lostHand()
                    return action
                }
            }
            if (!sleeping && (!cursor || digits == 3)) {
                return motion.track(now, cx, cy, scale, threshold, cooldown)
            }
            motion.lostHand()
            return null
        }
        motion.lostHand()
        if (!initialized || pinch >= .55f && pinchStart < 0) {
            x = horizontal.filter(now, map(if (invertX) tipX else 1f - tipX) * 1000f, smoothing) / 1000f
            y = vertical.filter(now, map(tipY) * 1000f, smoothing) / 1000f
            initialized = true
        }
        if (pinchStart >= 0) {
            val elapsed = now - pinchStart
            if (pinch > .52f) {
                pinchStart = -1
                if (!longSent) return if (elapsed < 550) GestureCommand.Tap(x, y)
                    else GestureCommand.LongPress(x, y)
            } else if (!longSent && elapsed >= 550) {
                longSent = true
                return GestureCommand.LongPress(x, y)
            }
        } else if (pinch >= .55f) {
            armed = true
        } else if (armed && pinch < .36f) {
            pinchStart = now
            longSent = false
        }
        return null
    }
}
