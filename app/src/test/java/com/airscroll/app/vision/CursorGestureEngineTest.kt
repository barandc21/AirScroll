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
        frame(33, pinch = .40f, x = .8f)
        assertTrue(engine.x in .38f.. .48f)
        val anchor = engine.x
        frame(66, fingers = 0, pinch = .29f, x = .7f)
        assertNull(frame(100, pinch = .44f, x = .1f))
        val tap = frame(150, pinch = .45f) as Tap
        assertEquals(anchor, tap.x, .001f)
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

    @Test fun stationaryHoldsHaveInvisibleGraceThenFireOnce() {
        for (mask in listOf(0, 7, 31)) {
            val e = CursorGestureEngine()
            fun stationary(t: Long) = e.update(t, .5f, .5f, .5f, .5f, .15f, 1f, mask)
            val duration = when (mask) { 0 -> 850L; 7 -> 900L; else -> 1300L }
            val expected = when (mask) { 0 -> GlobalBack; 7 -> GlobalHome; else -> ToggleSleep }
            for (t in 0L..240L step 16) assertNull(stationary(t))
            assertEquals(Hold.NONE, e.hold)
            assertNull(stationary(250))
            assertNotEquals(Hold.NONE, e.hold)
            for (t in 260L until 250L + duration step 10) assertNull(stationary(t))
            assertNull(stationary(249 + duration))
            assertEquals(expected, stationary(250 + duration))
            assertNull(stationary(800 + duration))
        }
    }

    @Test fun movementOrRotationResetsEveryHoldWithoutFreezingPointer() {
        for (mask in listOf(0, 7, 31)) {
            for (tipOnly in listOf(false, true)) {
                val e = CursorGestureEngine()
                for (i in 0..120) {
                    val offset = if (i % 2 == 0) 0f else .012f
                    val tip = if (tipOnly) .5f + offset else .5f
                    val palm = if (tipOnly) .5f else .5f + offset
                    assertNull(e.update(i * 20L, tip, .5f, palm, .5f, .1f, 1f, mask))
                    assertEquals(Hold.NONE, e.hold)
                    if (i == 1 && tipOnly) assertTrue(e.x < .5f)
                }
            }
        }
    }

    @Test fun slowDriftAndPoseLossBothCancelVisibleCharge() {
        frame(0, 0)
        frame(350, 0, x = .52f)
        assertTrue(engine.progress > 0f)
        frame(500, 0, x = .535f)
        assertEquals(Hold.NONE, engine.hold)
        assertEquals(0f, engine.progress, 0f)
        frame(900, 0, x = .535f)
        assertTrue(engine.progress > 0f)
        frame(950, 16, x = .535f)
        assertEquals(Hold.NONE, engine.hold)
    }

    @Test fun interruptionCancelsPinchAndHold() {
        frame(0)
        frame(33, pinch = .25f)
        engine.interrupt()
        assertNull(frame(100))
        frame(200, 7)
        frame(600, 7)
        engine.interrupt()
        assertNull(frame(1400, 7))
        assertEquals(Hold.NONE, engine.hold)
    }

    @Test fun individuallyDisabledGesturesCannotFire() {
        for (mask in listOf(0, 7, 31, 3, 16)) {
            val e = CursorGestureEngine()
            for (i in 0..100) {
                val cy = if (mask == 3 && i > 0) .3f else .5f
                assertNull(e.update(20L * i, .5f, .5f, .5f, cy, .1f, 1f, mask,
                    allowSleep = mask != 31, allowBack = mask != 0,
                    allowHome = mask != 7, allowTwo = mask != 3))
            }
        }
    }

    @Test fun sleepBlocksOtherCommandsUntilSeparateWakeHold() {
        frame(0, 31)
        assertEquals(ToggleSleep, frame(1550, 31))
        assertNull(frame(3500, 31))
        assertTrue(engine.sleeping)
        frame(3600, 0)
        assertNull(frame(4800, 0))
        frame(4900, 31)
        assertEquals(ToggleSleep, frame(6450, 31))
        assertFalse(engine.sleeping)
    }

    @Test fun scrollModeAndOptionalSleep() {
        frame(0, 31, cursor = false)
        assertEquals(SwipeNext, frame(100, 31, y = .35f, cursor = false))
        assertNull(frame(1700, 31, cursor = false, sleep = false))
        assertFalse(engine.sleeping)
        frame(1800, 31, cursor = false)
        assertEquals(ToggleSleep, frame(3350, 31, cursor = false))
    }
}
