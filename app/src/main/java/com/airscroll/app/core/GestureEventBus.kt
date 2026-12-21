package com.airscroll.app.core

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

data class ServiceState(
    val running: Boolean = false,
    val paused: Boolean = false,
    val connected: Boolean = false,
    val activePackage: String? = null,
    val lastGesture: GestureCommand? = null,
    val fps: Float = 0f,
    val handDetected: Boolean = false,
    val error: String? = null
)

object GestureEventBus {
    val commands = MutableSharedFlow<GestureCommand>(
        extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val state = MutableStateFlow(ServiceState())

    fun reportForeground(packageName: String) {
        state.update { it.copy(activePackage = packageName) }
    }
}
