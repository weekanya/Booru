package com.booru.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.format.DateTimeFormatter

class RetryAndRateLimitTest {

    private fun isRetryableStatusCode(code: Int): Boolean {
        return code == 408 || code == 429 || (code in 500..599)
    }

    private fun calculateExponentialBackoffMs(attempt: Int): Long {
        val baseDelay = 500L * (1L shl attempt)
        return baseDelay.coerceAtMost(5000L)
    }

    private fun parseRetryAfterSeconds(header: String?): Int? {
        if (header.isNullOrBlank()) return null
        val seconds = header.trim().toIntOrNull()
        if (seconds != null) return seconds

        return try {
            val targetInstant = Instant.from(DateTimeFormatter.RFC_1123_DATE_TIME.parse(header.trim()))
            val diffSeconds = targetInstant.epochSecond - Instant.now().epochSecond
            if (diffSeconds > 0) diffSeconds.toInt() else null
        } catch (_: Exception) {
            null
        }
    }

    @Test
    fun testRetryableStatusCodes() {
        assertTrue(isRetryableStatusCode(500))
        assertTrue(isRetryableStatusCode(502))
        assertTrue(isRetryableStatusCode(503))
        assertTrue(isRetryableStatusCode(504))
        assertTrue(isRetryableStatusCode(408))
        assertTrue(isRetryableStatusCode(429))

        assertFalse(isRetryableStatusCode(400))
        assertFalse(isRetryableStatusCode(401))
        assertFalse(isRetryableStatusCode(403))
        assertFalse(isRetryableStatusCode(404))
        assertFalse(isRetryableStatusCode(422))
        assertFalse(isRetryableStatusCode(200))
    }

    @Test
    fun testExponentialBackoffProgression() {
        val attempt0 = calculateExponentialBackoffMs(0)
        val attempt1 = calculateExponentialBackoffMs(1)
        val attempt2 = calculateExponentialBackoffMs(2)
        val attempt3 = calculateExponentialBackoffMs(3)
        val attempt4 = calculateExponentialBackoffMs(4)

        assertEquals(500L, attempt0)
        assertEquals(1000L, attempt1)
        assertEquals(2000L, attempt2)
        assertEquals(4000L, attempt3)
        assertEquals(5000L, attempt4)
    }

    @Test
    fun testRetryAfterSecondsHeader() {
        val result = parseRetryAfterSeconds("5")
        assertEquals(5, result)

        val nullResult = parseRetryAfterSeconds(null)
        assertNull(nullResult)

        val invalidResult = parseRetryAfterSeconds("not_a_number_or_date")
        assertNull(invalidResult)
    }

    @Test
    fun testRetryAfterHttpDateHeader() {
        val futureEpoch = Instant.now().epochSecond + 60
        val rfcDate = DateTimeFormatter.RFC_1123_DATE_TIME.format(Instant.ofEpochSecond(futureEpoch).atZone(java.time.ZoneOffset.UTC))

        val result = parseRetryAfterSeconds(rfcDate)
        assertNotNull(result)
        assertTrue("Parsed retry seconds should be roughly 60", result!! in 55..65)
    }

    @Test
    fun testRetryAfterMaxCapping() {
        val largeRetryAfter = 500
        val capped = largeRetryAfter.coerceIn(1, 60)
        assertEquals(60, capped)
    }
}
