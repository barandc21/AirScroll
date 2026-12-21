package com.airscroll.app.vision

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class VisionPipelineTest {
    @Test fun watchdogRejectsStaleCallbacksWithoutThrottling() {
        val slot = FrameSlot()
        val first = slot.reserve(10)
        assertEquals(-1L, slot.reserve(1009))
        assertTrue(slot.expire(1010))
        val second = slot.reserve(1010)
        assertFalse(slot.owns(first))
        slot.finish(first)
        assertTrue(slot.owns(second))
        slot.finish(second)
        assertEquals(1011L, slot.reserve(1011))
    }

    @Test fun stripsPaddedRowsAndReusesStorage() {
        val rows = RgbaRows()
        val source = ByteBuffer.wrap(byteArrayOf(1,2,3,4,99,99,5,6,7,8))
        val packed = rows.read(source, 1, 2, 4, 6)
        val bytes = ByteArray(8)
        packed.get(bytes)
        assertArrayEquals(byteArrayOf(1,2,3,4,5,6,7,8), bytes)
        assertSame(packed, rows.read(source, 1, 2, 4, 6))
        assertSame(source, rows.read(source, 1, 2, 4, 4))
    }

    @Test fun radialClassificationSurvivesRotationAndHysteresis() {
        val f = FingerClassifier()
        val x = FloatArray(21)
        val y = FloatArray(21)
        for (i in 0..3) {
            x[6 + i * 4] = .1f
            x[8 + i * 4] = .115f
        }
        x[4] = .055f
        assertEquals(-1, f.classify(x, y, .1f))
        for (i in 0..3) x[8 + i * 4] = .13f
        x[4] = .065f
        assertEquals(31, f.classify(x, y, .1f))
        x[4] = .055f
        for (i in 0..3) x[8 + i * 4] = .11f
        assertEquals(31, f.classify(y, x, .1f))
        x[4] = .045f
        for (i in 0..3) x[8 + i * 4] = .10f
        assertEquals(0, f.classify(y, x, .1f))
        x[8] = .119f
        assertEquals(0, f.classify(x, y, .1f))
    }
}
