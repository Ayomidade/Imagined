package com.ayomidade.journal.android.patterns

import com.ayomidade.journal.android.i18n.AppLanguage
import com.ayomidade.journal.android.insights.InsightsCalculator
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.WeekStart
import com.ayomidade.journal.android.prompts.LocalPromptPacks
import com.ayomidade.journal.android.prompts.WritingPrompt
import com.ayomidade.journal.android.prompts.WritingPrompts
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * Pure template-based Weekly Review ("Your week") calculator covering the last 12 weeks.
 * Respects [WeekStart] and handles partial and empty weeks gracefully.
 */
object WeeklyReviewCalculator {

    const val CARD_WINDOW_START_HOUR = 18

    /**
     * Returns true when the Timeline "Your week" card should be shown: starting Sunday evening
     * (18:00 local time) through Monday so users do not miss the wrap-up overnight.
     */
    fun isCardWindowOpen(now: ZonedDateTime): Boolean = when (now.dayOfWeek) {
        DayOfWeek.SUNDAY -> now.hour >= CARD_WINDOW_START_HOUR
        DayOfWeek.MONDAY -> true
        else -> false
    }

    /** Returns the full ISO date span needed to compute [historyWeeks] plus one prior comparison week. */
    fun requiredDateRange(
        today: CalendarDate,
        weekStart: WeekStart,
        historyWeeks: Int = PatternThresholds.WEEKLY_HISTORY_COUNT,
    ): Pair<CalendarDate, CalendarDate> {
        val currentStart = InsightsCalculator.startOfWeek(today, weekStart)
        val earliestStart = currentStart.minusDays((historyWeeks.toLong()) * 7L)
        val latestEnd = currentStart.plusDays(6L)
        return earliestStart to if (latestEnd > today) today else latestEnd
    }

    fun computeHistory(
        entries: List<WeeklyReviewEntryRow>,
        tagLinks: List<WeeklyReviewTagRow>,
        today: CalendarDate,
        weekStart: WeekStart,
        historyWeeks: Int = PatternThresholds.WEEKLY_HISTORY_COUNT,
        language: AppLanguage = AppLanguage.EN,
    ): WeeklyReviewHistory {
        val currentWeekStart = InsightsCalculator.startOfWeek(today, weekStart)
        val tagsByEntry = HashMap<Long, MutableList<WeeklyReviewTagRow>>(tagLinks.size)
        for (link in tagLinks) {
            tagsByEntry.getOrPut(link.entryId) { ArrayList(2) }.add(link)
        }

        // Bucket entries by week start date.
        val entriesByWeekStart = HashMap<CalendarDate, MutableList<WeeklyReviewEntryRow>>()
        for (entry in entries) {
            val date = CalendarDate.parseOrNull(entry.entryDate) ?: continue
            if (date > today) continue
            val ws = InsightsCalculator.startOfWeek(date, weekStart)
            entriesByWeekStart.getOrPut(ws) { ArrayList() }.add(entry)
        }

        val weeks = ArrayList<WeeklyReviewData>(historyWeeks)
        for (offset in 0 until historyWeeks) {
            val ws = currentWeekStart.minusDays(offset.toLong() * 7L)
            val fullEnd = ws.plusDays(6L)
            val isCurrent = offset == 0
            val effectiveEnd = if (isCurrent && fullEnd > today) today else fullEnd
            val isPartial = isCurrent && effectiveEnd < fullEnd
            val totalDaysInRange = (effectiveEnd.toEpochDay() - ws.toEpochDay()).toInt() + 1

            val weekEntries = entriesByWeekStart[ws].orEmpty()
            val prevEntries = entriesByWeekStart[ws.minusDays(7L)].orEmpty()

            val dayMoodSums = HashMap<CalendarDate, Long>()
            val dayMoodCounts = HashMap<CalendarDate, Int>()
            val dayEntryCounts = HashMap<CalendarDate, Int>()
            val distinctDays = HashSet<CalendarDate>()
            val tagCounts = HashMap<String, Pair<String, Int>>() // normalized -> (display, count)
            var moodSum = 0L
            var ratedCount = 0

            for (entry in weekEntries) {
                val date = CalendarDate.parseOrNull(entry.entryDate) ?: continue
                distinctDays.add(date)
                dayEntryCounts[date] = (dayEntryCounts[date] ?: 0) + 1
                if (entry.mood in 1..5) {
                    moodSum += entry.mood.toLong()
                    ratedCount++
                    dayMoodSums[date] = (dayMoodSums[date] ?: 0L) + entry.mood.toLong()
                    dayMoodCounts[date] = (dayMoodCounts[date] ?: 0) + 1
                }
                val entryTags = tagsByEntry[entry.id].orEmpty()
                for (tag in entryTags) {
                    val prev = tagCounts[tag.normalizedName]
                    if (prev == null) {
                        tagCounts[tag.normalizedName] = tag.name to 1
                    } else {
                        tagCounts[tag.normalizedName] = prev.first to (prev.second + 1)
                    }
                }
            }

            val avgMood = if (ratedCount > 0) moodSum.toDouble() / ratedCount.toDouble() else null
            var prevSum = 0L
            var prevRated = 0
            for (pe in prevEntries) {
                if (pe.mood in 1..5) {
                    prevSum += pe.mood.toLong()
                    prevRated++
                }
            }
            val prevAvgMood = if (prevRated > 0) prevSum.toDouble() / prevRated.toDouble() else null
            val delta = if (avgMood != null && prevAvgMood != null) avgMood - prevAvgMood else null

            val lightestDay = dayMoodCounts.entries
                .map { (date, count) ->
                    val sum = dayMoodSums[date] ?: 0L
                    WeeklyLightestDay(
                        date = date,
                        averageMood = sum.toDouble() / count.toDouble(),
                        entryCount = dayEntryCounts[date] ?: count,
                    )
                }
                .maxWithOrNull(
                    compareBy<WeeklyLightestDay> { it.averageMood }
                        .thenBy { it.entryCount }
                        .thenByDescending { it.date.toEpochDay() },
                )

            val topTag = tagCounts.entries
                .map { (norm, pair) ->
                    WeeklyTopTag(name = pair.first, normalizedName = norm, entryCount = pair.second)
                }
                .maxWithOrNull(
                    compareBy<WeeklyTopTag> { it.entryCount }
                        .thenByDescending { it.normalizedName },
                )

            weeks.add(
                WeeklyReviewData(
                    weekStart = ws,
                    weekEnd = effectiveEnd,
                    isCurrentWeek = isCurrent,
                    isPartialWeek = isPartial,
                    daysWritten = distinctDays.size,
                    totalDaysInRange = totalDaysInRange,
                    entryCount = weekEntries.size,
                    ratedEntryCount = ratedCount,
                    averageMood = avgMood,
                    previousWeekAverageMood = prevAvgMood,
                    moodDelta = delta,
                    lightestDay = lightestDay,
                    topTag = topTag,
                    reflectionPrompt = weeklyPromptFor(ws, language),
                ),
            )
        }

        return WeeklyReviewHistory(weeks = weeks)
    }

    /** Picks a deterministic reflective question from the localized built-in prompts for the given week. */
    fun weeklyPromptFor(
        weekStart: CalendarDate,
        language: AppLanguage = AppLanguage.EN,
    ): WritingPrompt {
        val list = LocalPromptPacks.promptsFor(language).ifEmpty { WritingPrompts.ALL }
        val weekIndex = Math.floorDiv(weekStart.toEpochDay(), 7L)
        val idx = Math.floorMod(weekIndex * 11L + 5L, list.size.toLong()).toInt()
        return list[idx]
    }

    private fun CalendarDate.toEpochDay(): Long =
        LocalDate.of(year, month, day).toEpochDay()
}
