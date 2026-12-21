package com.airscroll.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.airscroll.app.R
import com.airscroll.app.core.*
import com.airscroll.app.databinding.ActivityMainBinding
import com.airscroll.app.service.CameraGestureService
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {
    private lateinit var ui: ActivityMainBinding
    private val prefs by lazy { AppSettings(this) }
    private val request = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ui = ActivityMainBinding.inflate(layoutInflater)
        setContentView(ui.root)
        ViewCompat.setOnApplyWindowInsetsListener(ui.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        with(ui) {
            camera.setOnClickListener { ask(Manifest.permission.CAMERA) }
            notification.setOnClickListener {
                if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) {
                    ask(Manifest.permission.POST_NOTIFICATIONS)
                } else open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
            accessibility.setOnClickListener { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            battery.setOnClickListener { open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            toggleService.setOnClickListener {
                val state = GestureEventBus.state.value
                when {
                    state.running -> stopService(Intent(this@MainActivity, CameraGestureService::class.java))
                    !granted(Manifest.permission.CAMERA) || !state.connected ->
                        Toast.makeText(this@MainActivity, R.string.missing, Toast.LENGTH_LONG).show()
                    else -> CameraGestureService.start(this@MainActivity)
                }
            }
            modes.check(when (prefs.mode) {
                Mode.AUTO -> R.id.autoMode
                Mode.CURSOR -> R.id.cursorMode
                Mode.SCROLL -> R.id.scrollMode
            })
            modes.addOnButtonCheckedListener { _, id, checked ->
                if (checked) {
                    prefs.mode = when (id) {
                        R.id.cursorMode -> Mode.CURSOR
                        R.id.scrollMode -> Mode.SCROLL
                        else -> Mode.AUTO
                    }
                    filter.isEnabled = prefs.mode == Mode.SCROLL
                    render(GestureEventBus.state.value)
                }
            }
            backends.check(when (prefs.backend) {
                Backend.AUTO -> R.id.auto_backend
                Backend.GPU -> R.id.gpu_backend
                Backend.CPU -> R.id.cpu_backend
            })
            backends.addOnButtonCheckedListener { _, id, checked ->
                if (checked) prefs.backend = when (id) {
                    R.id.gpu_backend -> Backend.GPU
                    R.id.cpu_backend -> Backend.CPU
                    else -> Backend.AUTO
                }
            }
            fistBack.isChecked = prefs.fistBack
            fistBack.setOnCheckedChangeListener { _, enabled -> prefs.fistBack = enabled }
            threeHome.isChecked = prefs.threeHome
            threeHome.setOnCheckedChangeListener { _, enabled -> prefs.threeHome = enabled }
            twoScroll.isChecked = prefs.twoScroll
            twoScroll.setOnCheckedChangeListener { _, enabled -> prefs.twoScroll = enabled }
            smoothing.value = prefs.smoothing
            smoothing.addOnChangeListener { _, value, _ -> prefs.smoothing = value }
            invertX.isChecked = prefs.invertX
            invertX.setOnCheckedChangeListener { _, enabled -> prefs.invertX = enabled }
            badge.isChecked = prefs.showBadge
            badge.setOnCheckedChangeListener { _, enabled -> prefs.showBadge = enabled }
            handSleep.isChecked = prefs.handSleep
            handSleep.setOnCheckedChangeListener { _, enabled -> prefs.handSleep = enabled }
            filter.isEnabled = prefs.mode == Mode.SCROLL
            filter.isChecked = prefs.isTargetAppFilterEnabled
            filter.setOnCheckedChangeListener { _, checked -> prefs.isTargetAppFilterEnabled = checked }
            invert.isChecked = prefs.invertDirection
            invert.setOnCheckedChangeListener { _, checked -> prefs.invertDirection = checked }
            haptics.isChecked = prefs.hapticsEnabled
            haptics.setOnCheckedChangeListener { _, checked -> prefs.hapticsEnabled = checked }
            sensitivity.value = 21f - (prefs.sensitivity * 100).roundToInt()
            cooldown.value = prefs.cooldownMs.toFloat()
            sensitivity.addOnChangeListener { _, value, _ ->
                prefs.sensitivity = (21f - value) / 100f
                updateLabels()
            }
            cooldown.addOnChangeListener { _, value, _ ->
                prefs.cooldownMs = value.toLong()
                updateLabels()
            }
            updateLabels()
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                GestureEventBus.state.collect { render(it) }
            }
        }
    }

    private fun updateLabels() {
        ui.sensitivityValue.text = getString(R.string.threshold, ui.sensitivity.value.roundToInt())
        ui.cooldownValue.text = getString(R.string.ms, prefs.cooldownMs)
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun ask(permission: String) {
        val history = getSharedPreferences("requests", MODE_PRIVATE)
        if (granted(permission) || (history.getBoolean(permission, false) &&
                !shouldShowRequestPermissionRationale(permission))) {
            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } else {
            history.edit().putBoolean(permission, true).apply()
            request.launch(permission)
        }
    }

    private fun open(intent: Intent) {
        runCatching { startActivity(intent) }.onFailure {
            Toast.makeText(this, R.string.unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun MaterialButton.mark(ok: Boolean) {
        setIconResource(if (ok) R.drawable.ic_check else R.drawable.ic_arrow)
        ViewCompat.setStateDescription(this, getString(if (ok) R.string.ready else R.string.pending))
    }

    private fun refresh() {
        ui.camera.mark(granted(Manifest.permission.CAMERA))
        ui.notification.mark(NotificationManagerCompat.from(this).areNotificationsEnabled())
        ui.battery.mark(getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName))
        render(GestureEventBus.state.value)
    }

    private fun render(state: ServiceState) = with(ui) {
        accessibility.mark(state.connected)
        packageValue.text = state.activePackage ?: getString(R.string.none)
        toggleService.setText(if (state.running) R.string.stop_service else R.string.start_service)
        statusValue.setText(when {
            state.paused -> R.string.paused
            state.running -> R.string.active
            else -> R.string.inactive
        })
        handValue.setText(if (state.handDetected) R.string.yes else R.string.no)
        cameraFps.text = getString(R.string.live_fps, state.cameraFps.toDouble())
        processedFps.text = getString(R.string.live_fps, state.processedFps.toDouble())
        inferenceMs.text = getString(R.string.latency, state.inferenceMs.toDouble())
        detectedPose.text = state.detectedPose
        processorValue.text = state.backend ?: getString(R.string.none)
        modeValue.setText(when {
            state.sleeping -> R.string.sleep_action
            !state.running && prefs.mode == Mode.AUTO -> R.string.auto_mode
            prefs.effectiveMode(state.activePackage) == Mode.CURSOR -> R.string.cursor_mode
            else -> R.string.scroll_mode
        })
        lastValue.setText(when (state.lastGesture) {
            is GestureCommand.Tap -> R.string.tap_action
            is GestureCommand.LongPress -> R.string.long_action
            GestureCommand.GlobalBack -> R.string.back_action
            GestureCommand.GlobalHome -> R.string.home_action
            GestureCommand.ToggleSleep -> if (state.sleeping) R.string.sleep_action else R.string.wake_action
            GestureCommand.SwipeNext -> R.string.up
            GestureCommand.SwipePrevious -> R.string.down
            null -> R.string.none
        })
        message.text = state.error ?: if (state.running && !state.connected)
            getString(R.string.disconnected) else ""
        message.isVisible = message.text.isNotEmpty()
    }
}
