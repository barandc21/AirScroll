package com.airscroll.app.service

import android.accessibilityservice.AccessibilityService
import android.graphics.*
import android.os.SystemClock
import android.view.*
import com.airscroll.app.R
import com.airscroll.app.core.*
import kotlin.math.min
import kotlin.math.roundToInt

/** Attached only for a live camera session. All drawing runs on the main thread. */
class CursorOverlayManager(service: AccessibilityService) : View(service) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val bounds = RectF()
    private val pointer = GestureEventBus.pointer
    private val redraw = Runnable { postInvalidateOnAnimation() }
    private val expiry = Runnable { invalidate() }
    private var attached = false
    private var badge = true
    private var badgeText = ""
    private var flashAt = -1000L
    private var mode = Mode.AUTO
    private var sleeping = false
    private val labels = arrayOf("", context.getString(R.string.back_action),
        context.getString(R.string.home_action), context.getString(R.string.sleep_action),
        context.getString(R.string.wake_action))
    private val cursorText = context.getString(R.string.cursor_badge)
    private val scrollText = context.getString(R.string.scroll_badge)
    private val sleepText = context.getString(R.string.sleep_badge)
    private val params = WindowManager.LayoutParams(
        -1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    fun update(state: ServiceState, showBadge: Boolean) {
        if (!state.running || state.paused || !state.connected) {
            detach()
            return
        }
        if (!attached) {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            try {
                wm.addView(this, params)
            } catch (_: WindowManager.BadTokenException) { return }
            attached = true
            pointer.invalidate = redraw
        }
        mode = state.mode
        sleeping = state.sleeping
        badge = showBadge
        if (showBadge) {
            val title = if (sleeping) sleepText else if (mode == Mode.CURSOR) cursorText else scrollText
            badgeText = "$title | ${state.detectedPose} | ${state.processedFps.roundToInt()} FPS"
        }
        removeCallbacks(expiry)
        if (!state.handDetected) {
            val remaining = synchronized(pointer) { pointer.seen + 1501L - SystemClock.uptimeMillis() }
            if (remaining > 0L) postDelayed(expiry, remaining)
        }
        invalidate()
    }

    fun detach() {
        if (!attached) return
        pointer.invalidate = null
        removeCallbacks(expiry)
        wm.removeViewImmediate(this)
        attached = false
    }

    fun flash() {
        flashAt = SystemClock.uptimeMillis()
        invalidate()
    }

    private fun label(canvas: Canvas, text: String, x: Float, y: Float) {
        paint.style = Paint.Style.FILL
        paint.textSize = 11f * density
        val measured = paint.measureText(text)
        val available = width - 24f * density
        if (measured > available) paint.textSize *= available / measured
        val half = min(width * .5f, min(measured, available) * .5f + 10f * density)
        val center = x.coerceIn(half, width - half)
        val line = min(height - 14f * density, y)
        bounds.set(center - half, line - 12f * density, center + half, line + 12f * density)
        paint.color = 0xE51A292A.toInt()
        canvas.drawRoundRect(bounds, 13f * density, 13f * density, paint)
        paint.color = 0xFF9FFFD7.toInt()
        canvas.drawText(text, center, line + 4f * density, paint)
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        if (width < 110f * density || height == 0) return
        val x: Float
        val y: Float
        val hold: Hold
        val progress: Float
        val fresh: Boolean
        synchronized(pointer) {
            x = pointer.x * (width - 1)
            y = pointer.y * (height - 1)
            hold = pointer.hold
            progress = pointer.progress
            fresh = pointer.seen >= 0L && now - pointer.seen <= 1500L
        }
        if (badge && mode != Mode.AUTO) {
            label(canvas, badgeText, width - 100f * density, 48f * density)
        }
        if (!fresh) return
        val charging = hold != Hold.NONE && progress < 1f
        if (mode != Mode.CURSOR || sleeping) {
            if (charging) ring(canvas, width / 2f, 76f * density, hold, progress, 0f)
            return
        }
        val pulse = (1f - (now - flashAt) / 210f).coerceIn(0f, 1f)
        ring(canvas, x, y, if (charging) hold else Hold.NONE, progress, pulse)
        if (pulse > 0f) postInvalidateOnAnimation()
    }

    private fun ring(canvas: Canvas, x: Float, y: Float, hold: Hold, progress: Float, pulse: Float) {
        val radius = (10f + 6f * pulse) * density
        paint.style = Paint.Style.FILL
        paint.color = 0x4300FFB3
        canvas.drawCircle(x, y, radius + 6f * density, paint)
        paint.color = 0xD1132828.toInt()
        canvas.drawCircle(x, y, radius + 2f * density, paint)
        paint.color = if (pulse > 0f) Color.WHITE else 0xFF65FFCC.toInt()
        canvas.drawCircle(x, y, 3f * density, paint)
        paint.strokeWidth = 2f * density
        paint.style = Paint.Style.STROKE
        canvas.drawCircle(x, y, radius, paint)
        if (hold == Hold.NONE) return
        val r = radius + 6f * density
        bounds.set(x - r, y - r, x + r, y + r)
        paint.color = Color.WHITE
        paint.strokeWidth = 3f * density
        canvas.drawArc(bounds, -90f, 360f * progress, false, paint)
        label(canvas, labels[hold.ordinal], x, y + 35f * density)
    }
}
