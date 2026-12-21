package com.airscroll.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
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
    private var keyboards = emptySet<String>()
    private val foreground = ForegroundResolver { keyboards }

    private fun refreshKeyboards() {
        // Includes vendor and third-party keyboards without hardcoding their package IDs.
        try {
            keyboards = getSystemService(InputMethodManager::class.java)
                .enabledInputMethodList.mapTo(mutableSetOf()) { it.packageName }
        } catch (_: RuntimeException) {
            // Keep the previous list if the input method service is restarting.
        }
    }

    @Suppress("DEPRECATION")
    private fun AccessibilityNodeInfo.readPackage(): String? = try {
        packageName?.toString()
    } finally {
        if (Build.VERSION.SDK_INT < 33) recycle()
    }

    @Suppress("DEPRECATION")
    private fun resolveForeground(): String? {
        refreshKeyboards()
        val snapshot = runCatching { windows }.getOrNull().orEmpty()
        return try {
            foreground.resolve(
                activeWindows = {
                    snapshot.asSequence()
                        .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isActive }
                        .map { runCatching { it.root?.readPackage() }.getOrNull() }
                },
                activeRoot = { rootInActiveWindow?.readPackage() }
            )?.also(GestureEventBus::reportForeground)
        } finally {
            if (Build.VERSION.SDK_INT < 33) snapshot.forEach { it.recycle() }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val settings = AppSettings(this)
        GestureEventBus.state.update { it.copy(connected = true) }
        resolveForeground()
        collector?.cancel()
        collector = scope.launch {
            GestureEventBus.commands.collect { command ->
                val state = GestureEventBus.state.value
                if (state.running && !state.paused && settings.allows(resolveForeground())) {
                    val accepted = when (command) {
                        GestureCommand.SwipeNext -> swipe(!settings.invertDirection)
                        GestureCommand.SwipePrevious -> swipe(settings.invertDirection)
                    }
                    if (accepted && settings.hapticsEnabled) tick()
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val name = event.packageName?.toString()
            if (name != GestureEventBus.state.value.activePackage) refreshKeyboards()
            foreground.observe(name)?.let(GestureEventBus::reportForeground)
        }
    }

    @Suppress("DEPRECATION")
    private fun tick() {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            getSystemService(Vibrator::class.java)
        }
        if (vibrator.hasVibrator()) vibrator.vibrate(VibrationEffect.createOneShot(35L, 65))
    }

    @Suppress("DEPRECATION")
    private fun swipe(up: Boolean): Boolean {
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
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        scope.cancel()
        GestureEventBus.state.update { it.copy(connected = false, activePackage = null) }
        super.onDestroy()
    }
}
