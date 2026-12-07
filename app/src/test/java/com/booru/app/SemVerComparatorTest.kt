package com.booru.app

import com.booru.app.data.UpdateChecker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SemVerComparatorTest {

    @Test
    fun testBasicMajorMinorPatchComparison() {
        assertTrue(UpdateChecker.isNewerVersion("2.1", "2.0"))
        assertTrue(UpdateChecker.isNewerVersion("v2.1", "2.0"))
        assertTrue(UpdateChecker.isNewerVersion("2.0.1", "2.0"))
        assertTrue(UpdateChecker.isNewerVersion("3.0.0", "2.9.9"))

        assertFalse(UpdateChecker.isNewerVersion("2.0", "2.0"))
        assertFalse(UpdateChecker.isNewerVersion("1.9", "2.0"))
        assertFalse(UpdateChecker.isNewerVersion("2.0.0", "2.0"))
    }

    @Test
    fun testPreReleaseComparison() {

        assertTrue(UpdateChecker.isNewerVersion("2.1", "2.1-beta"))

        assertTrue(UpdateChecker.isNewerVersion("2.1-rc2", "2.1-rc1"))

        assertTrue(UpdateChecker.isNewerVersion("2.2-beta", "2.1"))
    }
}
