package com.airscroll.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForegroundResolverTest {
    private val resolver = ForegroundResolver { setOf("vendor.keyboard") }

    @Test fun activeApplicationWinsOverRootAndHistory() {
        resolver.observe("old.app")
        assertEquals("new.app", resolver.resolve(
            { sequenceOf(null, "com.android.systemui", "new.app") },
            { error("root should not be needed") }
        ))
        assertEquals("new.app", resolver.resolve({ emptySequence() }, { null }))
    }

    @Test fun activeRootWinsOverOldTargetWhenWindowAccessFails() {
        resolver.observe("com.instagram.android")
        assertEquals("other.app", resolver.resolve({ error("stale window") }, { "other.app" }))
    }

    @Test fun overlaysAndKeyboardsCannotReplaceApplication() {
        resolver.observe("com.instagram.lite")
        for (name in listOf(null, "", "android", "com.android.systemui", "vendor.keyboard")) {
            assertNull(resolver.observe(name))
            assertEquals("com.instagram.lite", resolver.resolve({ sequenceOf(name) }, { name }))
        }
    }

    @Test fun noForegroundWithoutValidSource() {
        assertNull(resolver.resolve({ emptySequence() }, { error("unavailable") }))
    }
}
