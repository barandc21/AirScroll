package com.airscroll.app.core

import android.content.Context

class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("gestures", Context.MODE_PRIVATE)

    var backend: Backend
        get() = Backend.valueOf(prefs.getString("backend", null) ?: "CPU")
        set(value) = prefs.edit().putString("backend", value.name).apply()

    var fistBack: Boolean
        get() = prefs.getBoolean("fistBack", true)
        set(value) = prefs.edit().putBoolean("fistBack", value).apply()

    var threeHome: Boolean
        get() = prefs.getBoolean("threeHome", true)
        set(value) = prefs.edit().putBoolean("threeHome", value).apply()

    var twoScroll: Boolean
        get() = prefs.getBoolean("twoScroll", true)
        set(value) = prefs.edit().putBoolean("twoScroll", value).apply()

    var mode: Mode
        get() = Mode.valueOf(prefs.getString("mode", null) ?: "AUTO")
        set(value) = prefs.edit().putString("mode", value.name).apply()

    var smoothing: Float
        get() = prefs.getFloat("smoothing", 20f).coerceIn(0f, 100f)
        set(value) = prefs.edit().putFloat("smoothing", value.coerceIn(0f, 100f)).apply()

    var invertX: Boolean
        get() = prefs.getBoolean("invertX", false)
        set(value) = prefs.edit().putBoolean("invertX", value).apply()

    var showBadge: Boolean
        get() = prefs.getBoolean("badge", true)
        set(value) = prefs.edit().putBoolean("badge", value).apply()

    var handSleep: Boolean
        get() = prefs.getBoolean("sleep", true)
        set(value) = prefs.edit().putBoolean("sleep", value).apply()

    fun effectiveMode(pkg: String?): Mode = when (val selected = mode) {
        Mode.AUTO -> if (pkg in targets) Mode.SCROLL else Mode.CURSOR
        else -> selected
    }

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
