package com.booru.app

import com.booru.app.data.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun comparesVersions() {
        assertTrue(UpdateChecker.isNewerVersion("v7.1", "7.0"))
        assertTrue(UpdateChecker.isNewerVersion("8.0", "7.9.9"))
        assertTrue(UpdateChecker.isNewerVersion("7.0", "7.0-beta"))
        assertFalse(UpdateChecker.isNewerVersion("7.0", "7.0"))
        assertFalse(UpdateChecker.isNewerVersion("6.9", "7.0"))
        assertFalse(UpdateChecker.isNewerVersion("7.0-beta.2", "7.0"))
    }

    @Test
    fun selectsReleaseApk() {
        val picked = UpdateChecker.selectReleaseApk(
            listOf("app-debug.apk" to "debug", "app-release.apk" to "release", "other.apk" to "other")
        )
        assertEquals("release", picked)
        assertNull(UpdateChecker.selectReleaseApk(listOf("app-debug.apk" to "debug")))
        assertNull(UpdateChecker.selectReleaseApk(listOf("a.apk" to "a", "b.apk" to "b")))
    }
}
