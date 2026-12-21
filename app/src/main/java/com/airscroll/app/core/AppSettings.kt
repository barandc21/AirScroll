package com.airscroll.app.core

import android.content.Context

class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("gestures", Context.MODE_PRIVATE)

    var isTargetAppFilterEnabled: Boolean
        get() = prefs.getBoolean("filter", true)
        set(value) = prefs.edit().putBoolean("filter", value).apply()

    var sensitivity: Float
        get() = prefs.getFloat("threshold", 0.18f).coerceIn(0.10f, 0.35f)
        set(value) = prefs.edit().putFloat("threshold", value.coerceIn(0.10f, 0.35f)).apply()

    var cooldownMs: Long
        get() = prefs.getLong("cooldown", 1300L).coerceIn(700L, 2500L)
        set(value) = prefs.edit().putLong("cooldown", value.coerceIn(700L, 2500L)).apply()

    var invertDirection: Boolean
        get() = prefs.getBoolean("invert", false)
        set(value) = prefs.edit().putBoolean("invert", value).apply()

    fun allows(packageName: String?) = !isTargetAppFilterEnabled || packageName in targets

    private val targets = setOf(
        "com.instagram.android", "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill", "com.google.android.youtube"
    )
}
