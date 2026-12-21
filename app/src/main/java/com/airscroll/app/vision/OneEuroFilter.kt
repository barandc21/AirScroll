package com.airscroll.app.vision

import kotlin.math.abs

/** Source coordinates use thousandths of the screen so beta follows screen speed. */
class OneEuroFilter(
    private val minCutoff: Float = 2.6f,
    private val beta: Float = .55f,
    private val dCutoff: Float = 1f
) {
    private var last = -1L
    private var previous = 0f
    private var velocity = 0f
    private var value = 0f

    fun reset() { last = -1L }

    private fun alpha(dt: Float, cutoff: Float): Float {
        val k = 6.2831853f * dt * cutoff
        return k / (1f + k)
    }

    fun filter(time: Long, input: Float, smoothing: Float = 20f): Float {
        if (last < 0) {
            velocity = 0f
            value = input
        } else {
            if (time <= last) return value
            val dt = ((time - last) / 1000f).coerceIn(.004f, .1f)
            velocity += alpha(dt, dCutoff) * ((input - previous) / dt - velocity)
            // Defaults at level 20. Ignore subpixel velocity noise when adapting the cutoff.
            val factor = 1.4f / (1f + smoothing.coerceIn(0f, 100f) * .02f)
            val speed = (abs(velocity) - 8f).coerceAtLeast(0f)
            val cutoff = factor * (minCutoff + beta * factor * speed)
            value += alpha(dt, cutoff) * (input - value)
        }
        last = time
        previous = input
        return value
    }
}
