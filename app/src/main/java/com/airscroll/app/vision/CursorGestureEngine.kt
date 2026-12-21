package com.airscroll.app.vision

import com.airscroll.app.core.GestureCommand
import com.airscroll.app.core.Hold
import com.airscroll.app.core.Pose
import kotlin.math.hypot

class CursorGestureEngine(initiallySleeping: Boolean = false) {
    private val horizontal = OneEuroFilter()
    private val vertical = OneEuroFilter()
    private val motion = MotionTracker()
    var x = .5f
        private set
    var y = .5f
        private set
    var hold = Hold.NONE
        private set
    var pose = Pose.NONE
        private set
    var progress = 0f
        private set
    var sleeping = initiallySleeping
        private set

    private var candidate = Hold.NONE
    private var holdStart = 0L
    private var originX = 0f
    private var originY = 0f
    private var originTipX = 0f
    private var originTipY = 0f
    private var prevTime = -1L
    private var prevX = 0f
    private var prevY = 0f
    private var prevTipX = 0f
    private var prevTipY = 0f
    private var latched = Pose.NONE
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
        prevTime = -1
        if (!keepLatch) latched = Pose.NONE
        interrupt()
    }

    // An occluded hand cannot finish a hold or click. Keep cursor and flick history
    // during short dropouts so a blurred frame does not restart pointer filtering.
    fun interrupt() {
        armed = false
        pinchStart = -1
        pose = Pose.NONE
        cancelHold()
    }

    private fun cancelHold() {
        candidate = Hold.NONE
        hold = Hold.NONE
        progress = 0f
    }

    private fun moving(now: Long, cx: Float, cy: Float, tx: Float, ty: Float): Boolean {
        val dt = (now - prevTime).coerceAtLeast(1L)
        val limit = .18f * dt / 1000f
        val fast = prevTime >= 0 && (hypot(cx - prevX, cy - prevY) > limit ||
            hypot(tx - prevTipX, ty - prevTipY) > limit)
        prevTime = now
        prevX = cx
        prevY = cy
        prevTipX = tx
        prevTipY = ty
        return fast || (candidate != Hold.NONE &&
            (hypot(cx - originX, cy - originY) > .03f ||
                hypot(tx - originTipX, ty - originTipY) > .03f))
    }

    private fun charge(now: Long, action: Hold, moved: Boolean): GestureCommand? {
        if (pose != latched) latched = Pose.NONE
        if (action == Hold.NONE || latched == pose) {
            cancelHold()
            return null
        }
        if (action != candidate || moved) {
            cancelHold()
            candidate = action
            originX = prevX
            originY = prevY
            originTipX = prevTipX
            originTipY = prevTipY
            holdStart = now
            return null
        }
        val elapsed = now - holdStart - 250L
        if (elapsed < 0) return null
        hold = action
        val duration = when (action) {
            Hold.BACK -> 850
            Hold.HOME -> 900
            else -> 1300
        }
        progress = (elapsed.toFloat() / duration).coerceIn(0f, 1f)
        if (elapsed < duration) return null
        latched = pose
        cancelHold()
        return when (action) {
            Hold.BACK -> GestureCommand.GlobalBack
            Hold.HOME -> GestureCommand.GlobalHome
            else -> {
                sleeping = !sleeping
                GestureCommand.ToggleSleep
            }
        }
    }

    private fun map(value: Float) = ((value - .16f) / .68f).coerceIn(0f, 1f)

    private fun point(now: Long, tx: Float, ty: Float, smoothing: Float, damp: Boolean) {
        val fx = horizontal.filter(now, map(tx) * 1000f, smoothing) / 1000f
        val fy = vertical.filter(now, map(ty) * 1000f, smoothing) / 1000f
        val weight = if (initialized && damp) .22f else 1f
        x += weight * (fx - x)
        y += weight * (fy - y)
        initialized = true
    }

    // Bits 0..3 are the four extended fingers. Bit 4 represents the thumb.
    fun update(
        now: Long, tipX: Float, tipY: Float, cx: Float, cy: Float, scale: Float,
        pinch: Float, fingers: Int, cursor: Boolean = true, invertX: Boolean = false,
        smoothing: Float = 20f, allowSleep: Boolean = true,
        threshold: Float = .09f, cooldown: Long = 1300L,
        allowBack: Boolean = true, allowHome: Boolean = true, allowTwo: Boolean = true
    ): GestureCommand? {
        if (!allowSleep) wake()
        val digits = fingers and 15
        val moved = moving(now, cx, cy, tipX, tipY)
        val pointer = cursor && !sleeping
        val pressing = pointer && armed && pinch < .30f
        val activePinch = pointer && (pinchStart >= 0 || pressing)
        pose = when {
            activePinch || (!pointer && pinch < .30f && fingers != 0) -> Pose.PINCH
            fingers == 0 -> Pose.FIST
            fingers == 31 -> Pose.OPEN
            digits == 7 -> Pose.THREE
            digits == 3 -> Pose.TWO
            else -> Pose.POINT
        }

        // Point even during tentative poses. Only an actual pinch freezes the anchor.
        if (pointer && !activePinch) {
            point(now, if (invertX) tipX else 1f - tipX, tipY, smoothing, pinch < .42f)
        }
        val action = when {
            pose == Pose.OPEN && allowSleep -> if (sleeping) Hold.WAKE else Hold.SLEEP
            pointer && pose == Pose.FIST && allowBack -> Hold.BACK
            pointer && pose == Pose.THREE && allowHome -> Hold.HOME
            else -> Hold.NONE
        }
        val fired = charge(now, action, moved)
        if (fired != null || sleeping) {
            armed = false
            pinchStart = -1
            motion.lostHand()
            return fired
        }
        if (!cursor || (pose == Pose.TWO && allowTwo)) {
            armed = false
            pinchStart = -1
            return motion.track(now, cx, cy, scale, threshold, cooldown, twoFinger = cursor)
        }
        motion.lostHand()
        if (pinchStart >= 0) {
            val elapsed = now - pinchStart
            if (pinch > .44f) {
                pinchStart = -1
                armed = true
                if (!longSent) return if (elapsed < 550) GestureCommand.Tap(x, y)
                    else GestureCommand.LongPress(x, y)
            } else if (!longSent && elapsed >= 550) {
                longSent = true
                return GestureCommand.LongPress(x, y)
            }
        } else if (pressing) {
            pinchStart = now
            longSent = false
        } else if (pinch > .44f) {
            armed = pose == Pose.POINT
        }
        return null
    }
}
