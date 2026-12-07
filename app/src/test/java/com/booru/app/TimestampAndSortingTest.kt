package com.booru.app

import com.booru.app.data.parser.TimestampParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class TimestampAndSortingTest {

    @Test
    fun testUnixSecondsParsing() {
        val parsed = TimestampParser.parseToEpochSeconds(1724937600L)
        assertEquals(1724937600L, parsed)

        val parsedString = TimestampParser.parseToEpochSeconds("1724937600")
        assertEquals(1724937600L, parsedString)
    }

    @Test
    fun testUnixMillisecondsParsing() {
        val millis = 1724937600000L
        val parsed = TimestampParser.parseToEpochSeconds(millis)
        assertEquals(1724937600L, parsed)

        val parsedString = TimestampParser.parseToEpochSeconds("1724937600000")
        assertEquals(1724937600L, parsedString)
    }

    @Test
    fun testIso8601UtcParsing() {
        val t1 = TimestampParser.parseToEpochSeconds("2026-08-29T14:32:10Z")
        val expected = Instant.parse("2026-08-29T14:32:10Z").epochSecond
        assertEquals(expected, t1)
    }

    @Test
    fun testIso8601WithMillisParsing() {
        val t = TimestampParser.parseToEpochSeconds("2026-08-29T14:32:10.000Z")
        val expected = Instant.parse("2026-08-29T14:32:10.000Z").epochSecond
        assertEquals(expected, t)
    }

    @Test
    fun testIso8601WithOffsetParsing() {
        val t = TimestampParser.parseToEpochSeconds("2026-08-29T14:32:10+03:00")
        val expected = OffsetDateTime.parse("2026-08-29T14:32:10+03:00").toEpochSecond()
        assertEquals(expected, t)
    }

    @Test
    fun testDateOnlyParsing() {
        val t = TimestampParser.parseToEpochSeconds("2026-08-29")
        val expected = LocalDate.parse("2026-08-29").atStartOfDay(ZoneOffset.UTC).toEpochSecond()
        assertEquals(expected, t)
    }

    @Test
    fun testLocalDateTimeParsing() {
        val t = TimestampParser.parseToEpochSeconds("2026-08-29 14:32:10")
        val expected = LocalDateTime.of(2026, 8, 29, 14, 32, 10).toEpochSecond(ZoneOffset.UTC)
        assertEquals(expected, t)
    }

    @Test
    fun testRfc1123Parsing() {
        val t = TimestampParser.parseToEpochSeconds("Wed, 21 Oct 2026 07:28:00 GMT")
        val expected = ZonedDateTime.parse("Wed, 21 Oct 2026 07:28:00 GMT", DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond()
        assertEquals(expected, t)
    }

    @Test
    fun testInvalidAndEmptyDateParsing() {
        assertEquals(0L, TimestampParser.parseToEpochSeconds("not_a_valid_date"))
        assertEquals(0L, TimestampParser.parseToEpochSeconds(""))
        assertEquals(0L, TimestampParser.parseToEpochSeconds("   "))
        assertEquals(0L, TimestampParser.parseToEpochSeconds(null))
        assertEquals(0L, TimestampParser.parseToEpochSeconds(-100L))
    }

    @Test
    fun testDateProgression() {
        val t1 = TimestampParser.parseToEpochSeconds("2026-08-29T14:32:10Z")
        val t2 = TimestampParser.parseToEpochSeconds("2026-08-28T14:32:10Z")
        val t3 = TimestampParser.parseToEpochSeconds("2026-08-27T14:32:10Z")

        assertTrue("2026-08-29 must be newer than 2026-08-28", t1 > t2)
        assertTrue("2026-08-28 must be newer than 2026-08-27", t2 > t3)
    }

    @Test
    fun testSortingNewestWithKnownAndUnknownDates() {
        val postNewest = RemoteMedia(
            id = "1",
            url = "https://example.com/new.jpg",
            preview = "https://example.com/p_new.jpg",
            tags = "tag",
            score = 10,
            source = "Gelbooru",
            rating = "s",
            createdAt = TimestampParser.parseToEpochSeconds("2026-08-29T12:00:00Z")
        )

        val postMiddle = RemoteMedia(
            id = "2",
            url = "https://example.com/mid.jpg",
            preview = "https://example.com/p_mid.jpg",
            tags = "tag",
            score = 50,
            source = "Rule34",
            rating = "s",
            createdAt = TimestampParser.parseToEpochSeconds("2026-08-28T12:00:00Z")
        )

        val postOld = RemoteMedia(
            id = "3",
            url = "https://example.com/old.jpg",
            preview = "https://example.com/p_old.jpg",
            tags = "tag",
            score = 100,
            source = "Yande.re",
            rating = "s",
            createdAt = TimestampParser.parseToEpochSeconds("2026-08-27T12:00:00Z")
        )

        val postNoDate = RemoteMedia(
            id = "999999",
            url = "https://example.com/nodate.jpg",
            preview = "https://example.com/p_nodate.jpg",
            tags = "tag",
            score = 200,
            source = "Realbooru",
            rating = "s",
            createdAt = 0L
        )

        val list = listOf(postNoDate, postOld, postNewest, postMiddle)

        val sorted = list.sortedWith(
            compareByDescending<RemoteMedia> { it.createdAt > 0 }
                .thenByDescending { it.createdAt }
                .thenByDescending { it.score }
        )

        assertEquals("Newest post must be first", postNewest.id, sorted[0].id)
        assertEquals("Middle post must be second", postMiddle.id, sorted[1].id)
        assertEquals("Old post must be third", postOld.id, sorted[2].id)
        assertEquals("No date post must be last", postNoDate.id, sorted[3].id)
    }

    @Test
    fun testTieBreakersOnScoreForSameDateAndZeroDate() {
        val sameDateHigh = RemoteMedia(id = "1", url = "u1", preview = "p1", tags = "t", score = 100, source = "s", rating = "s", createdAt = 1000L)
        val sameDateLow = RemoteMedia(id = "2", url = "u2", preview = "p2", tags = "t", score = 20, source = "s", rating = "s", createdAt = 1000L)
        val zeroDateHigh = RemoteMedia(id = "3", url = "u3", preview = "p3", tags = "t", score = 500, source = "s", rating = "s", createdAt = 0L)
        val zeroDateLow = RemoteMedia(id = "4", url = "u4", preview = "p4", tags = "t", score = 5, source = "s", rating = "s", createdAt = 0L)

        val mutableList = mutableListOf(zeroDateLow, sameDateLow, zeroDateHigh, sameDateHigh)

        mutableList.sortWith(
            compareByDescending<RemoteMedia> { it.createdAt > 0 }
                .thenByDescending { it.createdAt }
                .thenByDescending { it.score }
        )

        assertEquals("1", mutableList[0].id)
        assertEquals("2", mutableList[1].id)
        assertEquals("3", mutableList[2].id)
        assertEquals("4", mutableList[3].id)
    }

    @Test
    fun testHighPostIdDoesNotAffectSortingWhenCreatedAtIsZero() {
        val validDate = RemoteMedia(id = "10", url = "u1", preview = "p1", tags = "t", score = 1, source = "s", rating = "s", createdAt = 500L)
        val hugeIdNoDate = RemoteMedia(id = "9999999999", url = "u2", preview = "p2", tags = "t", score = 1, source = "s", rating = "s", createdAt = 0L)

        val list = mutableListOf(hugeIdNoDate, validDate)
        list.sortWith(
            compareByDescending<RemoteMedia> { it.createdAt > 0 }
                .thenByDescending { it.createdAt }
                .thenByDescending { it.score }
        )

        assertEquals("Valid date must always come before zero date regardless of ID", "10", list[0].id)
        assertEquals("Zero date must be last regardless of huge ID", "9999999999", list[1].id)
    }
}
