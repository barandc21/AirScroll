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
        assertEquals(SwipeNext, sample(420, .7f))
    }

    @Test fun downward() {
        sample(0, .2f)
        assertEquals(SwipePrevious, sample(100, .5f))
    }

    @Test fun slowMovementExpires() {
        sample(0, .7f)
        assertNull(sample(421, .4f))
    }

    @Test fun sidewaysMotionIsIgnored() {
        sample(0, .7f)
        assertNull(sample(110, .49f, .7f))
    }

    @Test fun diagonalAboveRatioIsAccepted() {
        sample(0, .7f)
        assertEquals(SwipeNext, sample(100, .46f, .7f))
    }

    @Test fun smallDistantPalmTriggersBelowScreenThreshold() {
        sample(0, .5f, scale = .05f)
        assertNull(sample(62, .47f, scale = .05f))
        assertEquals(SwipeNext, sample(124, .45f, scale = .05f))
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
            detector.track(0, .5f, .5f, .04f, threshold, 700L)
            return detector.track(62, .5f, .53f, .04f, threshold, 700L)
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

    @Test fun customSettings() {
        fun input(t: Long, y: Float) = tracker.track(t, .5f, y, .25f, .20f, 700L)
        input(0, .8f)
        assertNull(input(100, .65f))
        assertEquals(SwipeNext, input(200, .3f))
        assertNull(input(900, .3f))
        assertEquals(SwipePrevious, input(1000, .8f))
    }
}
