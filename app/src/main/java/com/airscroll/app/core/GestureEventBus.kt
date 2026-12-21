package com.airscroll.app.core

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

data class ServiceState(
    val mode: Mode = Mode.AUTO,
    val sleeping: Boolean = false,
    val backend: String? = null,
    val cameraFps: Float = 0f,
    val processedFps: Float = 0f,
    val inferenceMs: Float = 0f,
    val detectedPose: String = Pose.NONE.label,
    val running: Boolean = false,
    val paused: Boolean = false,
    val connected: Boolean = false,
    val activePackage: String? = null,
    val lastGesture: GestureCommand? = null,
    val handDetected: Boolean = false,
    val error: String? = null
) {
    fun withoutVision() = copy(
        handDetected = false, backend = null, detectedPose = Pose.NONE.label,
        cameraFps = 0f, processedFps = 0f, inferenceMs = 0f
    )
}

data class Action(val command: GestureCommand, val mode: Mode, val packageName: String?)

// A single reusable mailbox keeps pointer updates out of dashboard recompositions.
class Pointer {
    var x = .5f
    var y = .5f
    var hold = Hold.NONE
    var progress = 0f
    var seen = -1L
    @Volatile var invalidate: Runnable? = null

    @Synchronized fun publish(x: Float, y: Float, hold: Hold, progress: Float, seen: Long) {
        this.x = x
        this.y = y
        this.hold = hold
        this.progress = progress
        this.seen = seen
        invalidate?.run()
    }
}

object GestureEventBus {
    val pointer = Pointer()
    val commands = MutableSharedFlow<Action>(
        extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val state = MutableStateFlow(ServiceState())

    fun reportForeground(packageName: String) {
        state.update { it.copy(activePackage = packageName) }
    }
}
