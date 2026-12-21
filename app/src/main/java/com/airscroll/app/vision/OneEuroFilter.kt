package com.airscroll.app.vision

import kotlin.math.abs

/** Source coordinates use thousandths of the screen so beta follows screen speed. */
class OneEuroFilter(
    private val minCutoff: Float = 1.2f,
    private val beta: Float = .015f,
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

    fun filter(time: Long, input: Float, smoothing: Float = 50f): Float {
        if (last < 0) {
            velocity = 0f
            value = input
        } else {
            if (time <= last) return value
            val dt = (time - last) / 1000f
            velocity += alpha(dt, dCutoff) * ((input - previous) / dt - velocity)
            val cutoff = (minCutoff + beta * abs(velocity)) * (150f - smoothing) / 100f
            value += alpha(dt, cutoff) * (input - value)
        }
        last = time
        previous = input
        return value
    }
}
