package com.ayomidade.journal.android.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.TimeZone

class CalendarDateTest {

    @Test
    fun parseAndFormatIso_roundTrips() {
        val date = CalendarDate.parse("2026-12-17")
        assertEquals(2026, date.year)
        assertEquals(12, date.month)
        assertEquals(17, date.day)
        assertEquals("2026-12-17", date.toIsoString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsNonexistentDate() {
        CalendarDate.parse("2026-02-30")
    }

    @Test
    fun utcMillisRoundTrip_independentOfDefaultTimeZone() {
        val originalTz = TimeZone.getDefault()
        try {
            val zones = listOf("America/Los_Angeles", "UTC", "Pacific/Kiritimati", "Asia/Tokyo")
            val date = CalendarDate(2026, 3, 8)
            for (zoneId in zones) {
                TimeZone.setDefault(TimeZone.getTimeZone(zoneId))
                val roundTripped = CalendarDate.fromUtcMillis(date.toUtcStartOfDayMillis())
                assertEquals("Failed for zone $zoneId", date, roundTripped)
            }
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    @Test
    fun previousDay_handlesMonthAndLeapYearBoundaries() {
        assertEquals(CalendarDate(2024, 2, 29), CalendarDate(2024, 3, 1).previousDay())
        assertEquals(CalendarDate(2025, 2, 28), CalendarDate(2025, 3, 1).previousDay())
        assertEquals(CalendarDate(2025, 12, 31), CalendarDate(2026, 1, 1).previousDay())
    }

    @Test
    fun formatHeader_labelsTodayYesterdayAndOlderDates() {
        val today = CalendarDate(2026, 12, 17)
        assertEquals("Today", today.formatHeader(today, locale = Locale.US))
        assertEquals("Yesterday", CalendarDate(2026, 12, 16).formatHeader(today, locale = Locale.US))
        val sameYear = CalendarDate(2026, 11, 2).formatHeader(today, locale = Locale.US)
        assertTrue(sameYear.contains("Nov"))
        val priorYear = CalendarDate(2025, 11, 2).formatHeader(today, locale = Locale.US)
        assertTrue(priorYear.contains("2025"))
    }
}
