package com.airscroll.app.service

/** Only application packages may replace the last known foreground identity. */
internal class ForegroundResolver(private val keyboards: () -> Set<String>) {
    private var last: String? = null

    private fun application(name: String?): String? = name?.takeUnless {
        it.isBlank() || it == "android" || it == "com.android.systemui" ||
            it == "com.miui.systemui" || it in keyboards()
    }

    fun observe(name: String?): String? = application(name)?.also { last = it }

    fun resolve(activeWindows: () -> Sequence<String?>, activeRoot: () -> String?): String? {
        val window = runCatching {
            activeWindows().firstNotNullOfOrNull(::application)
        }.getOrNull()
        val current = window ?: runCatching { application(activeRoot()) }.getOrNull()
        if (current != null) last = current
        return application(last)
    }
}
