package com.airscroll.app.vision

import android.content.Context
import android.graphics.Bitmap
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
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.update
import kotlin.math.hypot

class HandGestureAnalyzer(context: Context, private val failure: (Exception) -> Unit) :
    ImageAnalysis.Analyzer, AutoCloseable {
    private val settings = AppSettings(context)
    private val engine = CursorGestureEngine()
    private val gate = HandGate()
    private val xs = FloatArray(21)
    private val ys = FloatArray(21)
    private val isFrameInFlight = AtomicBoolean()
    private val rotations = Array(4) {
        ImageProcessingOptions.builder().setRotationDegrees(it * 90).build()
    }
    private var pixels = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
    private var input: MPImage = BitmapImageBuilder(pixels).build()
    private var packed: ByteBuffer? = null
    private var nextFrame = 0L
    @Volatile private var rotation = 0
    @Volatile private var closed = false
    private var start = 0L
    private var count = 0
    private var fps = 0f
    private var lastMode = Mode.AUTO
    private var lastPackage: String? = null
    private var lastRotation = -1
    private var delegate = Delegate.GPU

    private fun create(context: Context, backend: Delegate): HandLandmarker {
        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("hand_landmarker.task")
                .setDelegate(backend).build())
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumHands(1)
            .setMinHandDetectionConfidence(.60f)
            .setMinHandPresenceConfidence(.55f)
            .setMinTrackingConfidence(.55f)
            .setResultListener { result, _ ->
                try {
                    process(result)
                } finally {
                    isFrameInFlight.set(false)
                }
            }
            .setErrorListener {
                isFrameInFlight.set(false)
                if (!closed) failure(it)
            }.build()
        return HandLandmarker.createFromOptions(context, options)
    }

    private val detector = try {
        create(context, delegate)
    } catch (e: Throwable) {
        if (e !is Exception && e !is LinkageError) throw e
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
            packed = null
        }
        val plane = image.planes[0]
        val buffer = plane.buffer
        buffer.rewind()
        if (plane.rowStride == w * 4) {
            pixels.copyPixelsFromBuffer(buffer)
        } else {
            val rows = packed ?: ByteBuffer.allocateDirect(w * h * 4).also { packed = it }
            rows.clear()
            val end = buffer.limit()
            for (row in 0 until h) {
                val offset = row * plane.rowStride
                buffer.limit(offset + w * 4)
                buffer.position(offset)
                rows.put(buffer)
            }
            buffer.limit(end)
            rows.flip()
            pixels.copyPixelsFromBuffer(rows)
        }
    }

    override fun analyze(image: ImageProxy) {
        try {
            val now = SystemClock.uptimeMillis()
            if (closed || now < nextFrame || !isFrameInFlight.compareAndSet(false, true)) return
            nextFrame = now + 30L
            rotation = image.imageInfo.rotationDegrees
            copyFrame(image)
            detector.detectAsync(input, rotations[rotation / 90], now)
        } catch (e: Exception) {
            isFrameInFlight.set(false)
            failure(e)
        } finally {
            image.close()
        }
    }

    private fun distance(a: Int, b: Int) = hypot(xs[a] - xs[b], ys[a] - ys[b])

    private fun fingers(scale: Float): Int {
        var mask = 0
        for (i in 0..3) {
            val tip = 8 + 4 * i
            if (distance(tip, 0) > distance(tip - 2, 0) + .12f * scale &&
                distance(tip, tip - 3) > .48f * scale) mask = mask or (1 shl i)
        }
        if (distance(4, 17) > distance(3, 17) + .12f * scale &&
            distance(4, 5) > .55f * scale) mask = mask or 16
        return mask
    }

    @Synchronized
    private fun process(result: HandLandmarkerResult) {
        if (closed) return
        val now = result.timestampMs()
        if (start == 0L) start = now
        if (now - start >= 1000L) {
            fps = count * 1000f / (now - start)
            start = now
            count = 0
        }
        count++
        val state = GestureEventBus.state.value
        val pkg = state.activePackage
        val mode = settings.effectiveMode(pkg)
        if (lastMode != mode || lastRotation != rotation || lastPackage != pkg) {
            gate.reset()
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
        if (!settings.handSleep) engine.wake()
        val command = if (accepted) {
            engine.update(now, xs[8], ys[8], cx, cy, scale, distance(4, 8) / scale,
                fingers(scale), mode == Mode.CURSOR, settings.invertX, settings.smoothing,
                settings.handSleep, settings.sensitivity, settings.cooldownMs)
        } else {
            engine.reset(keepLatch = now - GestureEventBus.pointer.seen <= 180L)
            null
        }
        if (accepted && (mode == Mode.CURSOR || engine.hold != Hold.NONE ||
                GestureEventBus.pointer.hold != Hold.NONE)) {
            GestureEventBus.pointer.publish(engine.x, engine.y, engine.hold, engine.progress, now)
        } else if (!accepted && state.handDetected) {
            val pointer = GestureEventBus.pointer
            pointer.publish(engine.x, engine.y, Hold.NONE, 0f, pointer.seen)
        }
        if (state.handDetected != accepted || state.mode != mode || state.fps != fps ||
            state.delegate != delegate.name || state.sleeping != engine.sleeping || command != null) {
            GestureEventBus.state.update {
                it.copy(mode = mode, delegate = delegate.name, handDetected = accepted, fps = fps,
                    sleeping = engine.sleeping, lastGesture = command ?: it.lastGesture)
            }
        }
        if (command != null && command != GestureCommand.ToggleSleep) {
            GestureEventBus.commands.tryEmit(Action(command, mode, pkg))
        }
    }

    @Synchronized fun disable() { closed = true }

    override fun close() {
        disable()
        try { detector.close() } finally { input.close() }
    }
}
