package com.airscroll.app.core

import android.content.Context

class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("gestures", Context.MODE_PRIVATE)

    var isTargetAppFilterEnabled: Boolean
        get() = prefs.getBoolean("filter", true)
        set(value) = prefs.edit().putBoolean("filter", value).apply()

    var hapticsEnabled: Boolean
        get() = prefs.getBoolean("haptics", true)
        set(value) = prefs.edit().putBoolean("haptics", value).apply()

    // Map v1.0's 0.10–0.35 range onto the new range, preserving the old default as 0.09.
    var sensitivity: Float
        get() {
            if (!prefs.contains("palmThreshold")) {
                sensitivity = (prefs.getFloat("threshold", 0.18f) / 2f)
            }
            return prefs.getFloat("palmThreshold", 0.09f).coerceIn(0.05f, 0.20f)
        }
        set(value) = prefs.edit().putFloat("palmThreshold", value.coerceIn(0.05f, 0.20f)).apply()

    var cooldownMs: Long
        get() = prefs.getLong("cooldown", 1300L).coerceIn(700L, 2500L)
        set(value) = prefs.edit().putLong("cooldown", value.coerceIn(700L, 2500L)).apply()

    var invertDirection: Boolean
        get() = prefs.getBoolean("invert", false)
        set(value) = prefs.edit().putBoolean("invert", value).apply()

    fun allows(packageName: String?) = !isTargetAppFilterEnabled || packageName in targets

    private val targets = setOf(
        "com.instagram.android", "com.instagram.lite",
        "com.zhiliaoapp.musically", "com.zhiliaoapp.musically.go",
        "com.ss.android.ugc.trill", "com.google.android.youtube"
    )
}
