package dev.herbert.ownclip.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class FormattersTest {

    @Test
    fun durationFormatsMinutesAndHours() {
        assertEquals("2:14", Formatters.duration(134))
        assertEquals("0:07", Formatters.duration(7))
        assertEquals("1:02:03", Formatters.duration(3723))
        assertNull(Formatters.duration(null))
    }

    @Test
    fun bytesUsesDecimalUnits() {
        assertEquals("42 MB", Formatters.bytes(42_000_000))
        assertEquals("9.4 MB", Formatters.bytes(9_400_000))
        assertEquals("1.2 GB", Formatters.bytes(1_288_490_188))
        assertEquals("512 B", Formatters.bytes(512))
        assertNull(Formatters.bytes(null))
    }

    @Test
    fun savedTimeIsRelativeForRecentDays() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 12, 16, 12, 0, 0, 0, zone).toInstant().toEpochMilli()

        val today = ZonedDateTime.of(2026, 12, 16, 10, 32, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("Today, 10:32", Formatters.savedTime(today, now, zone))

        val yesterday = ZonedDateTime.of(2026, 12, 15, 23, 50, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("Yesterday", Formatters.savedTime(yesterday, now, zone))

        val earlierThisYear = ZonedDateTime.of(2026, 12, 1, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("Dec 1", Formatters.savedTime(earlierThisYear, now, zone))

        val lastYear = ZonedDateTime.of(2025, 12, 1, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("Dec 1, 2025", Formatters.savedTime(lastYear, now, zone))
    }
}
