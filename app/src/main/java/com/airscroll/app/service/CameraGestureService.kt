package com.airscroll.app.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.Log
import android.util.Size
import android.view.Display
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.airscroll.app.R
import com.airscroll.app.core.GestureEventBus
import com.airscroll.app.ui.MainActivity
import com.airscroll.app.vision.HandGestureAnalyzer
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executors

class CameraGestureService : LifecycleService(), DisplayManager.DisplayListener {
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "AirScroll-Vision")
    }
    private val main by lazy { ContextCompat.getMainExecutor(this) }
    private val displays by lazy { getSystemService(DisplayManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val state = GestureEventBus.state
    private var generation = 0
    private var initializing = 0
    private var destroyed = false
    private var camera: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var analyzer: HandGestureAnalyzer? = null

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel), NotificationManager.IMPORTANCE_LOW)
        )
        displays.registerDisplayListener(this, null)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            STOP -> endSession()
            PAUSE -> if (state.value.running) {
                releaseCamera()
                state.update { it.copy(paused = true, handDetected = false, sleeping = false, delegate = null, fps = 0f) }
                showNotification(true)
            }
            START, RESUME -> if (!state.value.running || state.value.paused) {
                try {
                    showNotification(false)
                    state.update { it.copy(running = true, paused = false, lastGesture = null, error = null) }
                    openCamera(++generation)
                } catch (e: Exception) {
                    fail(generation, e)
                }
            }
            else -> endSession()
        }
        return START_NOT_STICKY
    }

    private fun openCamera(token: Int) {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (generation != token) return@addListener
            try {
                val provider = future.get()
                camera = provider
                initializing++
                worker.execute {
                    try {
                        val detector = HandGestureAnalyzer(applicationContext) {
                            main.execute { fail(token, it) }
                        }
                        main.execute {
                            if (generation != token) {
                                worker.execute { detector.close() }
                            } else {
                                analyzer = detector
                                try {
                                    bindAnalysis(provider, detector)
                                } catch (e: Exception) {
                                    fail(token, e)
                                }
                            }
                            initializationFinished()
                        }
                    } catch (e: Exception) {
                        main.execute {
                            fail(token, e)
                            initializationFinished()
                        }
                    }
                }
            } catch (e: Exception) {
                fail(token, e)
            }
        }, main)
    }

    @Suppress("DEPRECATION")
    private fun bindAnalysis(provider: ProcessCameraProvider, detector: HandGestureAnalyzer) {
        val stream = ImageAnalysis.Builder()
            .setTargetResolution(Size(320, 240))
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setTargetRotation(displays.getDisplay(Display.DEFAULT_DISPLAY).rotation)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        analysis = stream
        stream.setAnalyzer(worker, detector)
        provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, stream)
    }

    override fun onDisplayChanged(id: Int) {
        if (id == Display.DEFAULT_DISPLAY) analysis?.targetRotation = displays.getDisplay(id).rotation
    }
    override fun onDisplayAdded(id: Int) = Unit
    override fun onDisplayRemoved(id: Int) = Unit

    private fun fail(token: Int, error: Exception) {
        if (token != generation) return
        Log.e("AirScroll", "Camera pipeline failed", error)
        state.update { it.copy(error = getString(R.string.camera_error)) }
        endSession()
    }

    private fun releaseCamera() {
        generation++
        GestureEventBus.pointer.publish(.5f, .5f, com.airscroll.app.core.Hold.NONE, 0f, -1L)
        analysis?.let {
            it.clearAnalyzer()
            camera?.unbind(it)
        }
        analysis = null
        analyzer?.let {
            it.disable()
            worker.execute { it.close() }
        }
        analyzer = null
    }

    private fun endSession() {
        releaseCamera()
        state.update { it.copy(running = false, paused = false, fps = 0f, handDetected = false, sleeping = false, delegate = null) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // Keep GPU creation, submission and teardown on the same executor, even
    // when a stop arrives in the middle of asynchronous model creation.
    private fun initializationFinished() {
        initializing--
        if (destroyed && initializing == 0) worker.shutdown()
    }

    override fun onDestroy() {
        destroyed = true
        displays.unregisterDisplayListener(this)
        releaseCamera()
        state.update { it.copy(running = false, paused = false, fps = 0f, handDetected = false, sleeping = false, delegate = null) }
        if (initializing == 0) worker.shutdown()
        super.onDestroy()
    }

    private fun showNotification(paused: Boolean) {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        fun action(name: String) = PendingIntent.getService(
            this, 0, Intent(this, javaClass).setAction(name), flags
        )
        val note = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_hand)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(if (paused) R.string.paused else R.string.camera_active))
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(if (paused) R.string.resume else R.string.pause),
                action(if (paused) RESUME else PAUSE))
            .addAction(0, getString(R.string.stop), action(STOP))
            .build()
        if (Build.VERSION.SDK_INT >= 30) {
            startForeground(41, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
        } else {
            startForeground(41, note)
        }
    }

    companion object {
        private const val CHANNEL = "camera"
        private const val START = "start"
        private const val PAUSE = "pause"
        private const val RESUME = "resume"
        private const val STOP = "stop"

        fun start(context: Context) {
            ContextCompat.startForegroundService(context,
                Intent(context, CameraGestureService::class.java).setAction(START))
        }
    }
}
