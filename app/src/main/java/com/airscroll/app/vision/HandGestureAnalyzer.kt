package com.airscroll.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.airscroll.app.core.AppSettings
import com.airscroll.app.core.GestureEventBus
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import kotlinx.coroutines.flow.update

class HandGestureAnalyzer(context: Context, private val failure: (Exception) -> Unit) :
    ImageAnalysis.Analyzer, AutoCloseable {
    private val settings = AppSettings(context)
    private val tracker = MotionTracker()
    private var nextFrame = 0L
    private var start = 0L
    private var count = 0
    private var fps = 0f
    @Volatile private var closed = false

    private val detector = HandLandmarker.createFromOptions(
        context,
        HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("hand_landmarker.task").build())
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumHands(1)
            .setMinHandDetectionConfidence(0.35f)
            .setMinHandPresenceConfidence(0.35f)
            .setMinTrackingConfidence(0.35f)
            .setResultListener { result, _ -> process(result) }
            .setErrorListener { failure(it) }
            .build()
    )

    override fun analyze(image: ImageProxy) {
        try {
            val now = SystemClock.uptimeMillis()
            if (closed || now < nextFrame) return
            nextFrame = now + 62L
            val raw = image.toBitmap()
            val matrix = Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
            val bitmap = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            val input = BitmapImageBuilder(bitmap).build()
            try {
                detector.detectAsync(input, now)
            } finally {
                input.close()
            }
        } catch (e: Exception) {
            failure(e)
        } finally {
            image.close()
        }
    }

    @Synchronized
    private fun process(result: HandLandmarkerResult) {
        if (closed) return
        val time = result.timestampMs()
        if (start == 0L) start = time
        if (time - start >= 1000L) {
            fps = count * 1000f / (time - start)
            start = time
            count = 0
        }
        count++
        val hand = result.landmarks().firstOrNull()
        val motion = if (hand == null) {
            tracker.lostHand()
            null
        } else {
            val wrist = hand[0]
            val index = hand[5]
            val middle = hand[9]
            val pinky = hand[17]
            tracker.track(
                time,
                (wrist.x() + index.x() + middle.x() + pinky.x()) / 4f,
                (wrist.y() + index.y() + middle.y() + pinky.y()) / 4f,
                kotlin.math.hypot(middle.x() - wrist.x(), middle.y() - wrist.y()),
                settings.sensitivity, settings.cooldownMs
            )
        }
        GestureEventBus.state.update {
            if (!it.running || it.paused) it else it.copy(
                fps = fps, handDetected = hand != null, lastGesture = motion ?: it.lastGesture
            )
        }
        if (motion != null) GestureEventBus.commands.tryEmit(motion)
    }

    @Synchronized
    fun disable() { closed = true }

    // Called on the same serial executor as analyze().
    override fun close() {
        disable()
        detector.close()
    }
}
