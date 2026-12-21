package com.airscroll.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.airscroll.app.core.AppSettings
import com.airscroll.app.core.GestureCommand
import com.airscroll.app.core.GestureEventBus
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.update

class ScrollAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collector: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        val settings = AppSettings(this)
        GestureEventBus.state.update { it.copy(connected = true) }
        collector?.cancel()
        collector = scope.launch {
            GestureEventBus.commands.collect { command ->
                val state = GestureEventBus.state.value
                if (state.running && !state.paused && settings.allows(state.activePackage)) {
                    when (command) {
                        GestureCommand.SwipeNext -> swipe(!settings.invertDirection)
                        GestureCommand.SwipePrevious -> swipe(settings.invertDirection)
                    }
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            GestureEventBus.state.update { it.copy(activePackage = event.packageName?.toString()) }
        }
    }

    @Suppress("DEPRECATION")
    private fun swipe(up: Boolean) {
        val wm = getSystemService(WindowManager::class.java)
        val (width, height) = if (Build.VERSION.SDK_INT >= 30) {
            wm.currentWindowMetrics.bounds.let { it.width() to it.height() }
        } else {
            DisplayMetrics().apply { wm.defaultDisplay.getRealMetrics(this) }
                .let { it.widthPixels to it.heightPixels }
        }
        val path = Path().apply {
            moveTo(width * .5f, height * if (up) .78f else .22f)
            lineTo(width * .5f, height * if (up) .22f else .78f)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 260L)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        scope.cancel()
        GestureEventBus.state.update { it.copy(connected = false, activePackage = null) }
        super.onDestroy()
    }
}
