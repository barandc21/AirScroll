package com.airscroll.app.vision

import com.airscroll.app.core.GestureCommand.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MotionTrackerTest {
    private val tracker = MotionTracker()
    private fun sample(time: Long, y: Float, x: Float = .5f, scale: Float = .25f) =
        tracker.track(time, x, y, scale, .09f, 1300L)

    @Test fun upwardAtWindowBoundary() {
        assertNull(sample(0, .8f))
        assertNull(sample(150, .76f))
        assertEquals(SwipeNext, sample(320, .7f))
    }

    @Test fun downward() {
        sample(0, .2f)
        assertEquals(SwipePrevious, sample(100, .5f))
    }

    @Test fun slowMovementExpires() {
        sample(0, .7f)
        assertNull(sample(321, .4f))
    }

    @Test fun sidewaysMotionIsIgnored() {
        sample(0, .7f)
        assertNull(sample(110, .48f, .7f))
    }

    @Test fun diagonalAboveRatioIsAccepted() {
        sample(0, .7f)
        assertEquals(SwipeNext, sample(100, .46f, .7f))
    }

    @Test fun smallDistantPalmTriggersBelowScreenThreshold() {
        sample(0, .5f, scale = .07f)
        assertNull(sample(62, .47f, scale = .07f))
        assertEquals(SwipeNext, sample(124, .44f, scale = .07f))
    }

    @Test fun largePalmUsesScreenThreshold() {
        sample(0, .5f)
        assertNull(sample(62, .55f))
        assertEquals(SwipePrevious, sample(124, .6f))
    }

    @Test fun degenerateScaleCannotTurnNoiseIntoSwipe() {
        sample(0, .5f, scale = 0f)
        assertNull(sample(62, .51f, scale = 0f))
    }

    @Test fun sensitivityScalesRelativeThreshold() {
        fun flick(threshold: Float): com.airscroll.app.core.GestureCommand? {
            val detector = MotionTracker()
            detector.track(0, .5f, .5f, .07f, threshold, 700L)
            return detector.track(62, .5f, .545f, .07f, threshold, 700L)
        }
        assertEquals(SwipePrevious, flick(.05f))
        assertNull(flick(.20f))
    }

    @Test fun missingHandResetsBaseline() {
        sample(0, .7f)
        tracker.lostHand()
        assertNull(sample(200, .2f))
    }

    @Test fun returnDoesNotReverseAndCooldownHasFreshBaseline() {
        sample(0, .7f)
        assertEquals(SwipeNext, sample(100, .4f))
        tracker.lostHand()
        assertNull(sample(200, .8f))
        assertNull(sample(1399, .8f))
        assertNull(sample(1400, .3f))
        assertEquals(SwipePrevious, sample(1500, .6f))
    }

    @Test fun twoValidFramesAcquireAndBriefBlurPreservesTracking() {
        val gate = HandGate()
        fun valid(t: Long, scale: Float = .05f) = gate.accept(t, .2f, .4f, scale)
        assertEquals(false, valid(0, .049f))
        assertEquals(false, valid(10))
        assertEquals(false, valid(20, Float.NaN))
        assertEquals(false, valid(30))
        assertEquals(true, valid(40))
        assertEquals(false, valid(90, 0f))
        assertEquals(true, gate.tracking)
        assertEquals(true, valid(340))
        assertEquals(false, valid(641))
        assertEquals(true, gate.discontinuity)
        assertEquals(true, valid(657))
    }

    @Test fun largeJumpNeedsOnlyOneConfirmationAndIgnoresSingleSpike() {
        val gate = HandGate()
        fun sample(t: Long, x: Float) = gate.accept(t, x, .5f, .12f)
        assertEquals(false, sample(0, .1f))
        assertEquals(true, sample(16, .1f))
        assertEquals(false, sample(32, .9f))
        assertEquals(true, sample(48, .12f))
        assertEquals(false, gate.discontinuity)
        assertEquals(false, sample(64, .9f))
        assertEquals(true, sample(80, .88f))
        assertEquals(true, gate.discontinuity)
        assertEquals(true, sample(96, .85f))
    }

    @Test fun fastAndSlowTwoFingerTravelAcrossScales() {
        for (scale in listOf(.06f, .12f, .23f)) {
            fun swipe(dt: Long): com.airscroll.app.core.GestureCommand? {
                val m = MotionTracker()
                m.track(0, .5f, .5f, scale, .09f, 700, true)
                return m.track(dt, .5f, .5f + .40f * scale, scale, .09f, 700, true)
            }
            assertEquals(SwipePrevious, swipe(100))
            assertNull(swipe(310))
        }
    }

    @Test fun highRateHistoryKeepsEntireWindow() {
        for (i in 0..79) assertNull(sample(i * 4L, .6f - i * .001f))
        assertEquals(SwipeNext, sample(320, .505f))
    }

    @Test fun customSettings() {
        fun input(t: Long, y: Float) = tracker.track(t, .5f, y, .25f, .20f, 700L)
        input(0, .8f)
        assertNull(input(100, .65f))
        assertEquals(SwipeNext, input(200, .3f))
        assertNull(input(900, .3f))
        assertEquals(SwipePrevious, input(1000, .8f))
    }
}
