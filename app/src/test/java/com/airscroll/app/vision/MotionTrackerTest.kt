package com.airscroll.app.vision

import com.airscroll.app.core.GestureCommand.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MotionTrackerTest {
    private val tracker = MotionTracker()
    private fun sample(time: Long, y: Float, x: Float = .5f) =
        tracker.track(time, x, y, .18f, 1300L)

    @Test fun upwardAtWindowBoundary() {
        assertNull(sample(0, .8f))
        assertNull(sample(150, .7f))
        assertEquals(SwipeNext, sample(300, .6f))
    }

    @Test fun downward() {
        sample(0, .2f)
        assertEquals(SwipePrevious, sample(100, .5f))
    }

    @Test fun slowMovementExpires() {
        sample(0, .7f)
        assertNull(sample(301, .4f))
    }

    @Test fun sidewaysMotionIsIgnored() {
        sample(0, .7f)
        assertNull(sample(110, .4f, .7f))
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
        fun input(t: Long, y: Float) = tracker.track(t, .5f, y, .35f, 700L)
        input(0, .8f)
        assertNull(input(100, .5f))
        assertEquals(SwipeNext, input(200, .3f))
        assertNull(input(900, .3f))
        assertEquals(SwipePrevious, input(1000, .8f))
    }
}
