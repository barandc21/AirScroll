package com.airscroll.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.airscroll.app.core.*
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import kotlinx.coroutines.flow.update
import kotlin.math.hypot

class HandGestureAnalyzer(context: Context, private val failure: (Exception) -> Unit) :
    ImageAnalysis.Analyzer, AutoCloseable {
    private val settings = AppSettings(context)
    private val engine = CursorGestureEngine(GestureEventBus.state.value.sleeping)
    private val fingers = FingerClassifier()
    private val gate = HandGate()
    private val xs = FloatArray(21)
    private val ys = FloatArray(21)
    private val slot = FrameSlot()
    private val main = Handler(Looper.getMainLooper())
    private val rows = RgbaRows()
    private val rotations = Array(4) {
        ImageProcessingOptions.builder().setRotationDegrees(it * 90).build()
    }
    private var pixels = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
    private var input: MPImage = BitmapImageBuilder(pixels).build()
    private var submittedNs = 0L
    private var cameraFrames = 0
    private var totalInferenceNs = 0L
    @Volatile private var rotation = 0
    @Volatile private var closed = false
    private var start = 0L
    private var results = 0
    private var lastMode = Mode.AUTO
    private var lastPackage: String? = null
    private var lastRotation = -1
    private var delegate = if (settings.backend == Backend.CPU) Delegate.CPU else Delegate.GPU

    private val watchdog = Runnable { slot.expire(SystemClock.uptimeMillis()) }
    private val report = object : Runnable {
        override fun run() {
            publishMetrics()
            if (!closed) main.postDelayed(this, 1000L)
        }
    }

    @Synchronized fun startTelemetry() {
        start = SystemClock.uptimeMillis()
        GestureEventBus.state.update { it.copy(backend = delegate.name) }
        main.postDelayed(report, 1000L)
    }

    @Synchronized private fun publishMetrics() {
        if (closed) return
        val now = SystemClock.uptimeMillis()
        val elapsed = (now - start).coerceAtLeast(1L)
        val cameraFps = cameraFrames * 1000f / elapsed
        val processedFps = results * 1000f / elapsed
        val inferenceMs = if (results == 0) 0f else totalInferenceNs / 1_000_000f / results
        GestureEventBus.state.update {
            it.copy(cameraFps = cameraFps, processedFps = processedFps, inferenceMs = inferenceMs,
                handDetected = results > 0 && it.handDetected,
                detectedPose = if (results == 0) Pose.NONE.label else it.detectedPose)
        }
        cameraFrames = 0
        results = 0
        totalInferenceNs = 0
        start = now
    }

    private fun create(context: Context, backend: Delegate): HandLandmarker {
        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("hand_landmarker.task")
                .setDelegate(backend).build())
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumHands(1)
            .setMinHandDetectionConfidence(.48f)
            .setMinHandPresenceConfidence(.45f)
            .setMinTrackingConfidence(.40f)
            .setResultListener { result, _ -> complete(result, SystemClock.elapsedRealtimeNanos()) }
            .setErrorListener {
                slot.clear()
                if (!closed) failure(it)
            }.build()
        return HandLandmarker.createFromOptions(context, options)
    }

    private val detector = try {
        create(context, delegate)
    } catch (e: Throwable) {
        if (delegate == Delegate.CPU || (e !is Exception && e !is LinkageError)) throw e
        Log.w("AirScroll", "GPU unavailable, retrying on CPU", e)
        delegate = Delegate.CPU
        create(context, delegate)
    }

    private fun copyFrame(image: ImageProxy) {
        val w = image.width
        val h = image.height
        // CameraX may negotiate a different sensor size. Rebuild only on a size change.
        if (pixels.width != w || pixels.height != h) {
            input.close()
            pixels = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            input = BitmapImageBuilder(pixels).build()
        }
        val plane = image.planes[0]
        pixels.copyPixelsFromBuffer(rows.read(plane.buffer, w, h, plane.pixelStride, plane.rowStride))
    }

    override fun analyze(image: ImageProxy) {
        try {
            val timestamp = synchronized(this) {
                if (closed) return
                cameraFrames++
                slot.reserve(SystemClock.uptimeMillis())
            }
            if (timestamp < 0L) return
            rotation = image.imageInfo.rotationDegrees
            copyFrame(image)
            submittedNs = SystemClock.elapsedRealtimeNanos()
            main.removeCallbacks(watchdog)
            main.postDelayed(watchdog, 1000L)
            detector.detectAsync(input, rotations[rotation / 90], timestamp)
        } catch (e: Exception) {
            slot.clear()
            if (!closed) failure(e)
        } finally {
            image.close()
        }
    }

    @Synchronized
    private fun complete(result: HandLandmarkerResult, finishedNs: Long) {
        val timestamp = result.timestampMs()
        if (closed || !slot.owns(timestamp)) return
        main.removeCallbacks(watchdog)
        try {
            results++
            totalInferenceNs += finishedNs - submittedNs
            process(result)
        } finally {
            slot.finish(timestamp)
        }
    }

    private fun distance(a: Int, b: Int) = hypot(xs[a] - xs[b], ys[a] - ys[b])

    private fun process(result: HandLandmarkerResult) {
        val now = result.timestampMs()
        val state = GestureEventBus.state.value
        val pkg = state.activePackage
        val mode = settings.effectiveMode(pkg)
        if (lastMode != mode || lastRotation != rotation || lastPackage != pkg) {
            gate.reset()
            fingers.reset()
            engine.reset(keepLatch = true)
            lastMode = mode
            lastRotation = rotation
            lastPackage = pkg
        }
        val hand = result.landmarks().firstOrNull()
        var valid = hand != null && hand.size >= 21
        if (valid && hand != null) {
            // MediaPipe projects landmarks back into original sensor coordinates.
            // Rotate points into display axes without rotating or allocating an image.
            for (i in 0..20) {
                val x = hand[i].x()
                val y = hand[i].y()
                if (!x.isFinite() || !y.isFinite()) { valid = false; break }
                when (rotation) {
                    90 -> { xs[i] = 1f - y; ys[i] = x }
                    180 -> { xs[i] = 1f - x; ys[i] = 1f - y }
                    270 -> { xs[i] = y; ys[i] = 1f - x }
                    else -> { xs[i] = x; ys[i] = y }
                }
            }
        }
        val cx = (xs[0] + xs[5] + xs[9] + xs[17]) * .25f
        val cy = (ys[0] + ys[5] + ys[9] + ys[17]) * .25f
        val scale = if (valid) distance(0, 9) else 0f
        val accepted = gate.accept(now, cx, cy, scale)
        if (gate.discontinuity) {
            engine.reset()
            fingers.reset()
        }
        if (!settings.handSleep) engine.wake()
        val mask = if (valid && scale >= .050f) fingers.classify(xs, ys, scale) else -1
        val command = if (accepted) {
            engine.update(now, xs[8], ys[8], cx, cy, scale, distance(4, 8) / scale,
                mask, mode == Mode.CURSOR, settings.invertX, settings.smoothing,
                settings.handSleep, settings.sensitivity, settings.cooldownMs,
                settings.fistBack, settings.threeHome, settings.twoScroll)
        } else {
            engine.interrupt()
            null
        }
        if (accepted && (mode == Mode.CURSOR || engine.hold != Hold.NONE ||
                GestureEventBus.pointer.hold != Hold.NONE)) {
            GestureEventBus.pointer.publish(engine.x, engine.y, engine.hold, engine.progress, now)
        } else if (!accepted && state.handDetected) {
            val pointer = GestureEventBus.pointer
            pointer.publish(engine.x, engine.y, Hold.NONE, 0f, pointer.seen)
        }
        val pose = engine.pose.label
        if (state.handDetected != gate.tracking || state.mode != mode || state.detectedPose != pose ||
            state.sleeping != engine.sleeping || command != null) {
            GestureEventBus.state.update {
                it.copy(mode = mode, handDetected = gate.tracking, detectedPose = pose,
                    sleeping = engine.sleeping, lastGesture = command ?: it.lastGesture)
            }
        }
        if (command != null && command != GestureCommand.ToggleSleep) {
            GestureEventBus.commands.tryEmit(Action(command, mode, pkg))
        }
    }

    @Synchronized fun disable() {
        closed = true
        main.removeCallbacks(watchdog)
        main.removeCallbacks(report)
        slot.clear()
    }

    override fun close() {
        disable()
        try { detector.close() } finally { input.close() }
    }
}
