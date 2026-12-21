package com.airscroll.app.vision

import java.util.concurrent.atomic.AtomicBoolean

/** The MediaPipe timestamp identifies the owner. A late result may never unlock a newer frame. */
internal class FrameSlot {
    private val isFrameInFlight = AtomicBoolean(false)
    private var last = -1L
    private var started = 0L

    @Synchronized fun reserve(now: Long): Long {
        expire(now)
        if (!isFrameInFlight.compareAndSet(false, true)) return -1L
        started = now
        last = maxOf(last + 1L, now)
        return last
    }

    @Synchronized fun expire(now: Long): Boolean {
        if (!isFrameInFlight.get() || now - started < 1000L) return false
        isFrameInFlight.set(false)
        return true
    }

    @Synchronized fun owns(timestamp: Long) = isFrameInFlight.get() && timestamp == last

    @Synchronized fun finish(timestamp: Long) {
        if (timestamp == last) isFrameInFlight.set(false)
    }

    @Synchronized fun clear() { isFrameInFlight.set(false) }
}
