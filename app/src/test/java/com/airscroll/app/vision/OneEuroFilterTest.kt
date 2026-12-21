package com.airscroll.app.vision

import org.junit.Assert.*
import org.junit.Test

class OneEuroFilterTest {
    @Test fun initializesAndResetsWithoutDrift() {
        val f = OneEuroFilter()
        assertEquals(800f, f.filter(0, 800f), 0f)
        assertEquals(800f, f.filter(0, 15f), 0f)
        assertEquals(800f, f.filter(33, 800f), 0f)
        f.reset()
        assertEquals(20f, f.filter(66, 20f), 0f)
    }

    @Test fun defaultFollowsAFastStepAtHighFrameRate() {
        val f = OneEuroFilter()
        f.filter(0, 200f)
        assertTrue(f.filter(16, 800f) > 768f)
    }

    @Test fun boundsTimeStepForBurstsAndLongPauses() {
        fun after(dt: Long): Float {
            val f = OneEuroFilter()
            f.filter(0, 0f)
            return f.filter(dt, 1f)
        }
        assertEquals(after(4), after(1), 0f)
        assertEquals(after(100), after(1200), 0f)
    }

    @Test fun movementIncreasesResponseWhileJitterIsSuppressed() {
        fun response(step: Float, smoothing: Float = 50f): Float {
            val f = OneEuroFilter()
            f.filter(10, 0f)
            return f.filter(43, step, smoothing) / step
        }
        assertTrue(response(1f) < .35f)
        assertTrue(response(500f) > .85f)
        assertTrue(response(2f, 90f) < response(2f, 10f))
    }
}
