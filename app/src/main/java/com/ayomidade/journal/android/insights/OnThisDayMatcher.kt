package com.ayomidade.journal.android.insights

import com.ayomidade.journal.android.model.CalendarDate
import java.time.Year

/**
 * Computes candidate past ISO yyyy-MM-dd entry dates for "On this day" purely from plain
 * [CalendarDate] values (never timestamps or time zones).
 *
 * Leap-day policy:
 * - On Feb 29 of a leap year, matches earlier Feb 29 dates only.
 * - On Feb 28 of a leap year, matches earlier Feb 28 dates only.
 * - On Feb 28 of a non-leap year, matches earlier Feb 28 and Feb 29 dates so leap-day entries
 *   are still surfaced every year (displayed with their actual Feb 29 date badge).
 */
object OnThisDayMatcher {

    fun candidateDatesFor(today: CalendarDate, earliestYear: Int): List<String> {
        if (earliestYear >= today.year) return emptyList()
        val isTodayLeapYear = Year.isLeap(today.year.toLong())
        val isFeb28NonLeap = today.month == 2 && today.day == 28 && !isTodayLeapYear
        val isFeb29 = today.month == 2 && today.day == 29

        val result = ArrayList<String>((today.year - earliestYear) + 4)
        for (year in (today.year - 1) downTo earliestYear) {
            val isLeapYear = Year.isLeap(year.toLong())
            when {
                isFeb29 -> {
                    if (isLeapYear) {
                        result.add(CalendarDate(year, 2, 29).toIsoString())
                    }
                }
                isFeb28NonLeap -> {
                    if (isLeapYear) {
                        result.add(CalendarDate(year, 2, 29).toIsoString())
                    }
                    result.add(CalendarDate(year, 2, 28).toIsoString())
                }
                else -> {
                    result.add(CalendarDate(year, today.month, today.day).toIsoString())
                }
            }
        }
        return result
    }

    fun isLeapFallback(entryDate: CalendarDate, today: CalendarDate): Boolean =
        entryDate.month == 2 && entryDate.day == 29 && !(today.month == 2 && today.day == 29)

    fun yearsAgo(entryDate: CalendarDate, today: CalendarDate): Int =
        (today.year - entryDate.year).coerceAtLeast(1)
}
