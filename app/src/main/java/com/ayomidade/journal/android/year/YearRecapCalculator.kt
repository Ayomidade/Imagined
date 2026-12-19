package com.ayomidade.journal.android.year

import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.InsightsDayAggregate
import com.ayomidade.journal.android.model.Mood
import java.time.LocalDate
import java.time.Year
import java.time.YearMonth
import java.time.ZoneOffset

/**
 * Pure, time-zone-independent calculations for Year in Pixels and Year in Review.
 * Uses only [CalendarDate] / ISO yyyy-MM-dd entryDate strings so results do not shift across time zones.
 */
object YearRecapCalculator {

    fun yearBounds(year: Int): Pair<String, String> =
        String.format(java.util.Locale.ROOT, "%04d-01-01", year) to
            String.format(java.util.Locale.ROOT, "%04d-12-31", year)

    fun yearUtcMillisBounds(year: Int): Pair<Long, Long> {
        val start = LocalDate.of(year, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val endExclusive = LocalDate.of(year + 1, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        return start to (endExclusive - 1L)
    }

    /**
     * Returns true between 20 December and 31 January inclusive.
     */
    fun isYearReviewCardWindowOpen(today: CalendarDate): Boolean =
        (today.month == 12 && today.day >= 20) || (today.month == 1 && today.day <= 31)

    /**
     * Picks the featured review year for the timeline card:
     * in January, highlights the year that just ended; otherwise the current year.
     */
    fun featuredReviewYear(today: CalendarDate): Int =
        if (today.month == 1) today.year - 1 else today.year

    fun buildAvailableYears(
        yearsFromDb: List<Int>,
        currentYear: Int,
        selectedYear: Int? = null,
    ): List<Int> {
        val set = sortedSetOf<Int>(reverseOrder())
        set.add(currentYear)
        for (y in yearsFromDb) {
            if (y in 1970..2200) set.add(y)
        }
        if (selectedYear != null && selectedYear in 1970..2200) {
            set.add(selectedYear)
        }
        return set.toList()
    }

    fun buildYearInPixels(
        year: Int,
        aggregates: List<InsightsDayAggregate>,
        today: CalendarDate,
        availableYears: List<Int>,
    ): YearInPixelsData {
        val isLeap = Year.isLeap(year.toLong())
        val aggregateByDate = aggregates
            .filter { it.entryDate.startsWith(String.format(java.util.Locale.ROOT, "%04d-", year)) }
            .associateBy { it.entryDate }

        val days = ArrayList<YearPixelDay>(if (isLeap) 366 else 365)
        var daysWritten = 0
        var totalEntries = 0
        var longestStreak = 0
        var runningStreak = 0

        val stepHistogram = IntArray(6) // 1..5
        val monthMoodSums = IntArray(13) // 1..12
        val monthMoodCounts = IntArray(13)

        for (month in 1..12) {
            val length = YearMonth.of(year, month).lengthOfMonth()
            for (day in 1..length) {
                val date = CalendarDate(year, month, day)
                val iso = date.toIsoString()
                val agg = aggregateByDate[iso]
                val count = agg?.entryCount ?: 0
                val moodCount = agg?.moodCount ?: 0
                val avgMood = agg?.averageMood
                val pixel = YearPixelDay(
                    date = date,
                    entryCount = count,
                    moodCount = moodCount,
                    averageMood = avgMood,
                    isToday = date == today,
                    isFuture = date > today,
                )
                days.add(pixel)

                if (count > 0) {
                    daysWritten++
                    totalEntries += count
                    runningStreak++
                    if (runningStreak > longestStreak) longestStreak = runningStreak
                } else {
                    runningStreak = 0
                }

                if (agg != null && agg.moodCount > 0) {
                    monthMoodSums[month] += agg.moodSum
                    monthMoodCounts[month] += agg.moodCount
                    val step = YearPixelPalette.stepFor(avgMood)
                    if (step != null) {
                        stepHistogram[step]++
                    }
                }
            }
        }

        val mostCommonStep = (1..5)
            .filter { stepHistogram[it] > 0 }
            .maxWithOrNull(compareBy<Int> { stepHistogram[it] }.thenBy { it })

        val lightestMonth = (1..12)
            .filter { monthMoodCounts[it] > 0 }
            .maxWithOrNull(
                compareBy<Int> { monthMoodSums[it].toDouble() / monthMoodCounts[it].toDouble() }
                    .thenBy { monthMoodCounts[it] }
                    .thenByDescending { it },
            )

        val summary = YearSummary(
            year = year,
            daysWritten = daysWritten,
            totalEntries = totalEntries,
            mostCommonMood = mostCommonStep?.let { Mood.fromValue(it) },
            lightestMonth = lightestMonth,
            longestStreakDays = longestStreak,
        )

        return YearInPixelsData(
            year = year,
            isLeapYear = isLeap,
            days = days,
            summary = summary,
            availableYears = buildAvailableYears(availableYears, today.year, year),
        )
    }

    fun buildYearReview(
        year: Int,
        aggregates: List<InsightsDayAggregate>,
        lettersOpenedCount: Int,
        backupsMadeCount: Int,
        today: CalendarDate,
    ): YearReviewData {
        val pixels = buildYearInPixels(
            year = year,
            aggregates = aggregates,
            today = today,
            availableYears = listOf(year),
        )
        val prefix = String.format(java.util.Locale.ROOT, "%04d-", year)
        val yearAggs = aggregates.filter { it.entryDate.startsWith(prefix) }

        val monthSums = IntArray(13)
        val monthCounts = IntArray(13)
        val weekdayWrittenDays = IntArray(8) // 1..7 ISO Mon..Sun
        var overallMoodSum = 0L
        var overallMoodCount = 0L

        for (agg in yearAggs) {
            val date = CalendarDate.parseOrNull(agg.entryDate) ?: continue
            if (agg.entryCount > 0) {
                val dow = LocalDate.of(date.year, date.month, date.day).dayOfWeek.value
                weekdayWrittenDays[dow]++
            }
            if (agg.moodCount > 0) {
                monthSums[date.month] += agg.moodSum
                monthCounts[date.month] += agg.moodCount
                overallMoodSum += agg.moodSum.toLong()
                overallMoodCount += agg.moodCount.toLong()
            }
        }

        val mostConsistentWeekday = (1..7)
            .filter { weekdayWrittenDays[it] > 0 }
            .maxWithOrNull(compareBy<Int> { weekdayWrittenDays[it] }.thenByDescending { -it })

        val trend = (1..12).map { month ->
            if (monthCounts[month] > 0) {
                monthSums[month].toDouble() / monthCounts[month].toDouble()
            } else {
                null
            }
        }

        val averageOverall = if (overallMoodCount > 0L) {
            overallMoodSum.toDouble() / overallMoodCount.toDouble()
        } else {
            null
        }

        return YearReviewData(
            year = year,
            daysWritten = pixels.summary.daysWritten,
            entryCount = pixels.summary.totalEntries,
            longestStreakDays = pixels.summary.longestStreakDays,
            lightestMonth = pixels.summary.lightestMonth,
            mostConsistentWeekdayIso = mostConsistentWeekday,
            monthlyMoodTrend = trend,
            lettersOpenedCount = lettersOpenedCount.coerceAtLeast(0),
            backupsMadeCount = backupsMadeCount.coerceAtLeast(0),
            pixelSteps = pixels.days.map { it.moodStep },
            dayHasUnratedEntry = pixels.days.map { it.hasEntriesWithoutMood },
            averageMoodOverall = averageOverall,
        )
    }
}
