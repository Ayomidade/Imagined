package com.ayomidade.journal.android.patterns

import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.WeekStart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class WeeklyReviewCalculatorTest {

    @Test
    fun cardWindow_openSundayEveningThroughMondayOnly() {
        val zone = ZoneId.of("UTC")
        // Sunday 17:59 -> closed
        assertFalse(WeeklyReviewCalculator.isCardWindowOpen(ZonedDateTime.of(2026, 6, 28, 17, 59, 0, 0, zone)))
        // Sunday 18:00 -> open
        assertTrue(WeeklyReviewCalculator.isCardWindowOpen(ZonedDateTime.of(2026, 6, 28, 18, 0, 0, 0, zone)))
        // Monday 23:59 -> open
        assertTrue(WeeklyReviewCalculator.isCardWindowOpen(ZonedDateTime.of(2026, 6, 29, 23, 59, 0, 0, zone)))
        // Tuesday 00:00 -> closed
        assertFalse(WeeklyReviewCalculator.isCardWindowOpen(ZonedDateTime.of(2026, 6, 30, 0, 0, 0, 0, zone)))
        // Saturday 20:00 -> closed
        assertFalse(WeeklyReviewCalculator.isCardWindowOpen(ZonedDateTime.of(2026, 6, 27, 20, 0, 0, 0, zone)))
    }

    @Test
    fun computes12Weeks_withPartialCurrentWeekEmptyWeekDeltaAndTopTag() {
        // Wednesday 2026-07-01 (Monday-start week: 2026-06-29..2026-07-05, partial 3 days)
        val today = CalendarDate(2026, 7, 1)
        val entries = listOf(
            // Current partial week
            WeeklyReviewEntryRow(1L, "2026-06-29", 4),
            WeeklyReviewEntryRow(2L, "2026-06-30", 5),
            WeeklyReviewEntryRow(3L, "2026-06-30", 5),
            WeeklyReviewEntryRow(4L, "2026-07-01", 0), // unrated entry counts for days/entries
            // Prior week (2026-06-22..2026-06-28)
            WeeklyReviewEntryRow(5L, "2026-06-22", 2),
            WeeklyReviewEntryRow(6L, "2026-06-25", 4),
        )
        val tags = listOf(
            WeeklyReviewTagRow(1L, "Walk", "walk"),
            WeeklyReviewTagRow(2L, "Walk", "walk"),
            WeeklyReviewTagRow(3L, "Tea", "tea"),
        )
        val history = WeeklyReviewCalculator.computeHistory(entries, tags, today, WeekStart.MONDAY)
        assertEquals(12, history.weeks.size)

        val current = history.currentWeek!!
        assertTrue(current.isCurrentWeek)
        assertTrue(current.isPartialWeek)
        assertEquals(CalendarDate(2026, 6, 29), current.weekStart)
        assertEquals(CalendarDate(2026, 7, 1), current.weekEnd)
        assertEquals(3, current.totalDaysInRange)
        assertEquals(3, current.daysWritten)
        assertEquals(4, current.entryCount)
        assertEquals(3, current.ratedEntryCount)
        assertEquals(14.0 / 3.0, current.averageMood!!, 1e-6)
        assertEquals(3.0, current.previousWeekAverageMood!!, 1e-6)
        assertEquals(14.0 / 3.0 - 3.0, current.moodDelta!!, 1e-6)
        assertEquals(CalendarDate(2026, 6, 30), current.lightestDay!!.date)
        assertEquals("walk", current.topTag!!.normalizedName)
        assertEquals(2, current.topTag.entryCount)

        // Prior week has no week before it with mood -> null delta
        val prev = history.weeks[1]
        assertFalse(prev.isCurrentWeek)
        assertFalse(prev.isPartialWeek)
        assertEquals(3.0, prev.averageMood!!, 1e-6)
        assertNull(prev.moodDelta)

        // Older empty week handled kindly
        val empty = history.weeks[2]
        assertTrue(empty.isEmpty)
        assertEquals(0, empty.daysWritten)
        assertNull(empty.averageMood)
        assertNull(empty.lightestDay)
        assertNull(empty.topTag)
        assertNotNull(empty.reflectionPrompt)
    }

    @Test
    fun respectsSundayWeekStartAndDeterministicPrompt() {
        val today = CalendarDate(2026, 6, 28) // Sunday
        val entries = listOf(
            WeeklyReviewEntryRow(1L, "2026-06-28", 5),
            WeeklyReviewEntryRow(2L, "2026-06-27", 2), // Saturday belongs to previous Sunday-start week
        )
        val sunHistory = WeeklyReviewCalculator.computeHistory(entries, emptyList(), today, WeekStart.SUNDAY)
        assertEquals(CalendarDate(2026, 6, 28), sunHistory.currentWeek!!.weekStart)
        assertEquals(1, sunHistory.currentWeek!!.entryCount)
        assertEquals(1, sunHistory.weeks[1].entryCount)

        val p1 = WeeklyReviewCalculator.weeklyPromptFor(CalendarDate(2026, 6, 28))
        val p2 = WeeklyReviewCalculator.weeklyPromptFor(CalendarDate(2026, 6, 28))
        assertEquals(p1, p2)
    }
}
