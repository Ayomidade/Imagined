package com.ayomidade.journal.android.insights

import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.InsightsData
import com.ayomidade.journal.android.model.InsightsDayAggregate
import com.ayomidade.journal.android.model.JournalYearMonth
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.MoodCountRow
import com.ayomidade.journal.android.model.MoodTrendPoint
import com.ayomidade.journal.android.model.StreakSummary
import com.ayomidade.journal.android.model.TagWithCount
import com.ayomidade.journal.android.model.TimelineInsightsPreview
import com.ayomidade.journal.android.model.WeekStart
import com.ayomidade.journal.android.model.WeekdayCount
import com.ayomidade.journal.android.model.formatMedium
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Pure, time-zone-independent calculations for writing streaks, counts, word totals, mood trends,
 * and weekday cadence based solely on plain ISO entry dates.
 */
object InsightsCalculator {

    /** Counts words without allocating temporary substring lists. */
    fun countWords(text: CharSequence): Long {
        var count = 0L
        var inWord = false
        for (i in 0 until text.length) {
            val c = text[i]
            if (c.isLetterOrDigit()) {
                if (!inWord) {
                    count++
                    inWord = true
                }
            } else if (c != '\'' && c != '\u2019' && c != '-') {
                inWord = false
            }
        }
        return count
    }

    /**
     * Computes current and longest consecutive-day streaks up to [today].
     * If there is no entry for [today] yet, a streak ending yesterday stays active as current.
     */
    fun computeStreaks(dayDates: Collection<CalendarDate>, today: CalendarDate): StreakSummary {
        if (dayDates.isEmpty()) return StreakSummary()
        val todayLocal = LocalDate.of(today.year, today.month, today.day)
        val uniqueDates = HashSet<LocalDate>(dayDates.size * 2)
        for (date in dayDates) {
            val local = LocalDate.of(date.year, date.month, date.day)
            if (!local.isAfter(todayLocal)) {
                uniqueDates.add(local)
            }
        }
        if (uniqueDates.isEmpty()) return StreakSummary()

        var current = 0
        var cursor: LocalDate? = when {
            todayLocal in uniqueDates -> todayLocal
            todayLocal.minusDays(1) in uniqueDates -> todayLocal.minusDays(1)
            else -> null
        }
        while (cursor != null && cursor in uniqueDates) {
            current++
            cursor = cursor.minusDays(1)
        }

        val sorted = uniqueDates.sorted()
        var longest = 1
        var run = 1
        for (i in 1 until sorted.size) {
            if (sorted[i] == sorted[i - 1].plusDays(1)) {
                run++
                if (run > longest) longest = run
            } else {
                run = 1
            }
        }
        return StreakSummary(current = current, longest = longest)
    }

    fun orderedWeekdays(weekStart: WeekStart): List<Int> = when (weekStart) {
        WeekStart.MONDAY -> listOf(1, 2, 3, 4, 5, 6, 7)
        WeekStart.SUNDAY -> listOf(7, 1, 2, 3, 4, 5, 6)
    }

    fun startOfWeek(today: CalendarDate, weekStart: WeekStart): CalendarDate {
        val startIso = if (weekStart == WeekStart.MONDAY) 1 else 7
        val offset = (today.dayOfWeekIso() - startIso + 7) % 7
        return today.minusDays(offset.toLong())
    }

    fun computeTimelinePreview(
        dayAggregates: List<InsightsDayAggregate>,
        today: CalendarDate,
        weekStart: WeekStart,
    ): TimelineInsightsPreview {
        if (dayAggregates.isEmpty()) return TimelineInsightsPreview()
        val parsed = dayAggregates.mapNotNull { agg ->
            val date = CalendarDate.parseOrNull(agg.entryDate) ?: return@mapNotNull null
            date to agg
        }
        val streaks = computeStreaks(parsed.map { it.first }, today)
        val weekStartDate = startOfWeek(today, weekStart)
        var weekCount = 0
        var monthCount = 0
        var allTime = 0
        for ((date, agg) in parsed) {
            allTime += agg.entryCount
            if (date >= weekStartDate && date <= today) {
                weekCount += agg.entryCount
            }
            if (date.year == today.year && date.month == today.month && date <= today) {
                monthCount += agg.entryCount
            }
        }
        return TimelineInsightsPreview(
            currentStreak = streaks.current,
            longestStreak = streaks.longest,
            thisWeekCount = weekCount,
            thisMonthCount = monthCount,
            allTimeCount = allTime,
        )
    }

    fun computeInsights(
        dayAggregates: List<InsightsDayAggregate>,
        moodCounts: List<MoodCountRow>,
        topTags: List<TagWithCount>,
        totalWords: Long,
        today: CalendarDate,
        weekStart: WeekStart,
        locale: Locale = Locale.getDefault(),
    ): InsightsData {
        val parsed = dayAggregates.mapNotNull { agg ->
            val date = CalendarDate.parseOrNull(agg.entryDate) ?: return@mapNotNull null
            date to agg
        }
        val byDate = HashMap<CalendarDate, InsightsDayAggregate>(parsed.size * 2)
        val byMonthSum = HashMap<JournalYearMonth, Int>()
        val byMonthCount = HashMap<JournalYearMonth, Int>()
        val weekdayTotals = IntArray(8) // 1..7

        val weekStartDate = startOfWeek(today, weekStart)
        var weekCount = 0
        var monthCount = 0
        var allTimeCount = 0

        for ((date, agg) in parsed) {
            byDate[date] = agg
            allTimeCount += agg.entryCount
            if (date >= weekStartDate && date <= today) {
                weekCount += agg.entryCount
            }
            if (date.year == today.year && date.month == today.month && date <= today) {
                monthCount += agg.entryCount
            }
            weekdayTotals[date.dayOfWeekIso()] += agg.entryCount
            if (agg.moodCount > 0) {
                val ym = date.toYearMonth()
                byMonthSum[ym] = (byMonthSum[ym] ?: 0) + agg.moodSum
                byMonthCount[ym] = (byMonthCount[ym] ?: 0) + agg.moodCount
            }
        }

        val streaks = computeStreaks(parsed.map { it.first }, today)

        val trend7 = buildList(7) {
            for (offset in 6 downTo 0) {
                val date = today.minusDays(offset.toLong())
                val agg = byDate[date]
                val dowLabel = DayOfWeek.of(date.dayOfWeekIso()).getDisplayName(TextStyle.SHORT, locale)
                add(
                    MoodTrendPoint(
                        label = dowLabel,
                        fullLabel = date.formatMedium(locale),
                        averageMood = agg?.averageMood,
                        moodCount = agg?.moodCount ?: 0,
                    ),
                )
            }
        }

        val trend30 = buildList(30) {
            for (offset in 29 downTo 0) {
                val date = today.minusDays(offset.toLong())
                val agg = byDate[date]
                add(
                    MoodTrendPoint(
                        label = "${date.day}",
                        fullLabel = date.formatMedium(locale),
                        averageMood = agg?.averageMood,
                        moodCount = agg?.moodCount ?: 0,
                    ),
                )
            }
        }

        val currentMonth = today.toYearMonth()
        val trend12 = buildList(12) {
            for (offset in 11 downTo 0) {
                val ym = currentMonth.plusMonths(-offset.toLong())
                val count = byMonthCount[ym] ?: 0
                val sum = byMonthSum[ym] ?: 0
                val avg = if (count > 0) sum.toDouble() / count.toDouble() else null
                add(
                    MoodTrendPoint(
                        label = ym.formatShortMonth(locale),
                        fullLabel = ym.formatMonthYear(locale),
                        averageMood = avg,
                        moodCount = count,
                    ),
                )
            }
        }

        val moodMap = LinkedHashMap<Mood, Int>(Mood.entries.size)
        for (mood in Mood.entries) {
            moodMap[mood] = 0
        }
        for (row in moodCounts) {
            if (row.mood in 1..5) {
                moodMap[Mood.fromValue(row.mood)] = row.count
            }
        }

        val weekdayList = orderedWeekdays(weekStart).map { iso ->
            WeekdayCount(dayOfWeekIso = iso, count = weekdayTotals[iso])
        }

        return InsightsData(
            streaks = streaks,
            thisWeekCount = weekCount,
            thisMonthCount = monthCount,
            allTimeCount = allTimeCount,
            totalWords = totalWords,
            moodTrend7Days = trend7,
            moodTrend30Days = trend30,
            moodTrend12Months = trend12,
            moodCounts = moodMap,
            weekdayCounts = weekdayList,
            topTags = topTags,
        )
    }
}
