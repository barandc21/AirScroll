package com.airscroll.app.vision

import kotlin.math.hypot

/** Start ambiguous fingers as unknown so a first observation cannot imply a fist. */
class FingerClassifier {
    private var extended = 0
    private var known = 0

    fun reset() {
        extended = 0
        known = 0
    }

    private fun update(bit: Int, ratio: Float, low: Float, high: Float) {
        when {
            !ratio.isFinite() -> known = known and bit.inv()
            ratio > high -> {
                extended = extended or bit
                known = known or bit
            }
            ratio < low -> {
                extended = extended and bit.inv()
                known = known or bit
            }
        }
    }

    fun classify(xs: FloatArray, ys: FloatArray, scale: Float): Int {
        for (i in 0..3) {
            val tip = 8 + 4 * i
            val pip = tip - 2
            val radius = hypot(xs[tip] - xs[0], ys[tip] - ys[0])
            val joint = hypot(xs[pip] - xs[0], ys[pip] - ys[0])
            update(1 shl i, radius / joint, 1.06f, 1.24f)
        }
        update(16, hypot(xs[4] - xs[5], ys[4] - ys[5]) / scale, .48f, .62f)
        // Unknowns cannot qualify for a hold. The thumb is optional for 2/3 fingers.
        if (known and 15 != 15) return -1
        val digits = extended and 15
        if (known != 31 && (digits == 0 || digits == 15)) return -1
        return extended
    }
}
