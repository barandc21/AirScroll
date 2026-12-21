package com.airscroll.app.vision

import com.airscroll.app.core.GestureCommand.*
import com.airscroll.app.core.Hold
import org.junit.Assert.*
import org.junit.Test

class CursorGestureEngineTest {
    private val engine = CursorGestureEngine()
    private fun frame(t: Long, fingers: Int = 1, pinch: Float = 1f, x: Float = .5f,
        y: Float = .5f, cursor: Boolean = true, sleep: Boolean = true) =
        engine.update(t, x, y, .5f, y, .15f, pinch, fingers, cursor, allowSleep = sleep)

    @Test fun mirrorsClampsAndInverts() {
        frame(0, x = .1f, y = .89f)
        assertEquals(1f, engine.x, .001f)
        assertEquals(1f, engine.y, .001f)
        engine.reset()
        engine.update(50, .16f, .16f, .5f, .5f, .15f, 1f, 1, invertX = true)
        assertEquals(0f, engine.x, .001f)
        assertEquals(0f, engine.y, .001f)
    }

    @Test fun lockPreservesTargetThroughPinchAndRelease() {
        frame(0)
        frame(33, pinch = .54f, x = .8f)
        frame(66, fingers = 0, pinch = .35f, x = .8f)
        assertNull(frame(100, pinch = .52f))
        val tap = frame(150, pinch = .53f) as Tap
        assertEquals(.5f, tap.x, .001f)
        assertEquals(.5f, tap.y, .001f)
        assertNull(frame(200))
    }

    @Test fun noClickOnInitialPinchOrTrackingLoss() {
        frame(0, pinch = .1f)
        assertNull(frame(100))
        frame(133, pinch = .1f)
        engine.reset()
        assertNull(frame(200))
    }

    @Test fun longPressOnlyOnce() {
        frame(0)
        frame(33, pinch = .2f)
        assertNull(frame(582, pinch = .2f))
        assertTrue(frame(583, pinch = .2f) is LongPress)
        assertNull(frame(700, pinch = .2f))
        assertNull(frame(800))
    }

    @Test fun twoFingerSwipesRespectCooldown() {
        frame(0, 3)
        assertEquals(SwipeNext, frame(100, 3, y = .35f))
        assertNull(frame(200, 3, y = .6f))
        frame(1400, 3)
        assertEquals(SwipePrevious, frame(1500, 3, y = .65f))
    }

    @Test fun cancelledAndCompletedHolds() {
        frame(0, 0)
        frame(350, 0)
        assertEquals(.5f, engine.progress, .001f)
        frame(400)
        assertEquals(Hold.NONE, engine.hold)
        assertNull(frame(700, 0))
        assertEquals(GlobalBack, frame(1400, 0))
        assertNull(frame(1450, 0))
        frame(1500, 7)
        assertNull(frame(2299, 7))
        assertEquals(GlobalHome, frame(2300, 7))
    }

    @Test fun sleepBlocksOtherCommandsUntilSeparateWakeHold() {
        frame(0, 31)
        assertEquals(ToggleSleep, frame(1100, 31))
        assertNull(frame(2500, 31))
        assertTrue(engine.sleeping)
        frame(2600, 0)
        assertNull(frame(3500, 0))
        frame(3600, 31)
        assertEquals(ToggleSleep, frame(4700, 31))
        assertFalse(engine.sleeping)
    }

    @Test fun scrollModeAndOptionalSleep() {
        frame(0, 31, cursor = false)
        assertEquals(SwipeNext, frame(100, 31, y = .35f, cursor = false))
        assertNull(frame(1200, 31, cursor = false, sleep = false))
        assertFalse(engine.sleeping)
        frame(1300, 31, cursor = false)
        assertEquals(ToggleSleep, frame(2400, 31, cursor = false))
    }
}
