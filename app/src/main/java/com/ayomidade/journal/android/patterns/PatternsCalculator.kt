package com.ayomidade.journal.android.patterns

import com.ayomidade.journal.android.insights.InsightsCalculator
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.JournalYearMonth
import com.ayomidade.journal.android.model.WeekStart
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * Pure, deterministic, offline statistics engine for Patterns.
 * Uses only mood-rated visible entries (filtering happens in SQL and is guarded defensively here).
 */
object PatternsCalculator {

    private class TagAccum(
        val tagId: Long,
        val name: String,
        val normalizedName: String,
    ) {
        var totalCount = 0
        var totalSum = 0L
        var firstCount = 0
        var firstSum = 0L
        var secondCount = 0
        var secondSum = 0L
    }

    private class DayAccum(val epochDay: Long) {
        var moodSum = 0L
        var moodCount = 0
        var wordSum = 0L
        var entryCount = 0

        val meanMood: Double
            get() = if (moodCount > 0) moodSum.toDouble() / moodCount.toDouble() else 0.0
    }

    private class WeekAccum {
        val distinctDays = HashSet<Long>(8)
        var moodSum = 0L
        var moodCount = 0
    }

    fun compute(
        entries: List<RatedPatternEntryRow>,
        tagLinks: List<RatedEntryTagRow>,
        today: CalendarDate,
        weekStart: WeekStart = WeekStart.MONDAY,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): PatternsReport {
        val valid = ArrayList<RatedPatternEntryRow>(entries.size)
        var isAlreadySorted = true
        var prevDate = ""
        var prevCreated = Long.MIN_VALUE
        var prevId = Long.MIN_VALUE
        for (row in entries) {
            if (row.mood !in 1..5) continue
            if (CalendarDate.parseOrNull(row.entryDate) == null) continue
            if (isAlreadySorted) {
                val cmp = compareEntryOrder(prevDate, prevCreated, prevId, row.entryDate, row.createdAt, row.id)
                if (cmp > 0) isAlreadySorted = false
                prevDate = row.entryDate
                prevCreated = row.createdAt
                prevId = row.id
            }
            valid.add(row)
        }
        if (!isAlreadySorted) {
            valid.sortWith { a, b -> compareEntryOrder(a.entryDate, a.createdAt, a.id, b.entryDate, b.createdAt, b.id) }
        }

        val totalEntries = valid.size
        if (totalEntries == 0) {
            return PatternsReport(
                hasEnoughData = false,
                ratedEntryCount = 0,
                ratedDistinctDays = 0,
                computedForDate = today,
                zoneId = zoneId.id,
                weekStart = weekStart,
            )
        }

        // Map entryId -> (index, mood) for O(1) tag accumulation and chronological half splits.
        val entryIndexById = HashMap<Long, Int>(totalEntries * 2)
        val halfSplit = totalEntries / 2
        val firstHalfCount = halfSplit
        val secondHalfCount = totalEntries - halfSplit
        var totalMoodSum = 0L
        var firstHalfMoodSum = 0L
        var secondHalfMoodSum = 0L

        val byDay = HashMap<Long, DayAccum>(totalEntries.coerceAtLeast(16))
        val byWeek = HashMap<Long, WeekAccum>(64)
        val weekdayCounts = IntArray(8)
        val weekdaySums = LongArray(8)
        val weekdayFirstCounts = IntArray(8)
        val weekdayFirstSums = LongArray(8)
        val weekdaySecondCounts = IntArray(8)
        val weekdaySecondSums = LongArray(8)

        val todCounts = IntArray(4)
        val todSums = LongArray(4)
        val todFirstCounts = IntArray(4)
        val todFirstSums = LongArray(4)
        val todSecondCounts = IntArray(4)
        val todSecondSums = LongArray(4)

        val todayLocal = LocalDate.of(today.year, today.month, today.day)
        val currentMonth = today.toYearMonth()
        val previousMonth = currentMonth.plusMonths(-1)
        val currentMonthDays = HashSet<Long>(32)
        val previousMonthDays = HashSet<Long>(32)
        var currentMonthEntries = 0
        var currentMonthMoodSum = 0L
        var previousMonthEntries = 0
        var previousMonthMoodSum = 0L

        val weekStartIso = if (weekStart == WeekStart.MONDAY) 1 else 7
        val parsedLocalCache = HashMap<String, LocalDate>(totalEntries)

        for (idx in 0 until totalEntries) {
            val row = valid[idx]
            entryIndexById[row.id] = idx
            val mood = row.mood
            val moodLong = mood.toLong()
            val isFirstHalf = idx < halfSplit
            totalMoodSum += moodLong
            if (isFirstHalf) firstHalfMoodSum += moodLong else secondHalfMoodSum += moodLong

            val local = parsedLocalCache.getOrPut(row.entryDate) { LocalDate.parse(row.entryDate) }
            val epochDay = local.toEpochDay()
            val words = InsightsCalculator.countWords(row.title) + InsightsCalculator.countWords(row.body)

            val dayAcc = byDay.getOrPut(epochDay) { DayAccum(epochDay) }
            dayAcc.moodSum += moodLong
            dayAcc.moodCount++
            dayAcc.wordSum += words
            dayAcc.entryCount++

            val isoDow = local.dayOfWeek.value // 1..7
            weekdayCounts[isoDow]++
            weekdaySums[isoDow] += moodLong
            if (isFirstHalf) {
                weekdayFirstCounts[isoDow]++
                weekdayFirstSums[isoDow] += moodLong
            } else {
                weekdaySecondCounts[isoDow]++
                weekdaySecondSums[isoDow] += moodLong
            }

            val weekOffset = (isoDow - weekStartIso + 7) % 7
            val weekStartEpochDay = epochDay - weekOffset
            val weekAcc = byWeek.getOrPut(weekStartEpochDay) { WeekAccum() }
            weekAcc.distinctDays.add(epochDay)
            weekAcc.moodSum += moodLong
            weekAcc.moodCount++

            val hour = Instant.ofEpochMilli(row.createdAt).atZone(zoneId).hour
            val bucketIdx = timeOfDayIndex(hour)
            todCounts[bucketIdx]++
            todSums[bucketIdx] += moodLong
            if (isFirstHalf) {
                todFirstCounts[bucketIdx]++
                todFirstSums[bucketIdx] += moodLong
            } else {
                todSecondCounts[bucketIdx]++
                todSecondSums[bucketIdx] += moodLong
            }

            if (local.year == currentMonth.year && local.monthValue == currentMonth.month && !local.isAfter(todayLocal)) {
                currentMonthEntries++
                currentMonthMoodSum += moodLong
                currentMonthDays.add(epochDay)
            } else if (local.year == previousMonth.year && local.monthValue == previousMonth.month) {
                previousMonthEntries++
                previousMonthMoodSum += moodLong
                previousMonthDays.add(epochDay)
            }
        }

        val distinctDays = byDay.size
        val hasEnoughData = totalEntries >= PatternThresholds.MIN_RATED_ENTRIES &&
            distinctDays >= PatternThresholds.MIN_RATED_DAYS
        if (!hasEnoughData) {
            val lowRun = computeMaxConsecutiveLowDays(byDay)
            return PatternsReport(
                hasEnoughData = false,
                ratedEntryCount = totalEntries,
                ratedDistinctDays = distinctDays,
                showGentleSupportNote = lowRun >= PatternThresholds.SUPPORT_NOTE_CONSECUTIVE_DAYS,
                consecutiveLowDays = lowRun,
                computedForDate = today,
                zoneId = zoneId.id,
                weekStart = weekStart,
            )
        }

        // a) Tag mood patterns
        val (tagLifts, tagWeighs) = computeTagPatterns(
            valid = valid,
            entryIndexById = entryIndexById,
            tagLinks = tagLinks,
            halfSplit = halfSplit,
            totalEntries = totalEntries,
            totalMoodSum = totalMoodSum,
            firstHalfCount = firstHalfCount,
            firstHalfMoodSum = firstHalfMoodSum,
            secondHalfCount = secondHalfCount,
            secondHalfMoodSum = secondHalfMoodSum,
        )

        // b) Weekday patterns
        val weekdays = computeWeekdayPattern(
            weekStart = weekStart,
            totalEntries = totalEntries,
            counts = weekdayCounts,
            sums = weekdaySums,
            firstCounts = weekdayFirstCounts,
            firstSums = weekdayFirstSums,
            secondCounts = weekdaySecondCounts,
            secondSums = weekdaySecondSums,
        )

        // c) Time of day patterns
        val timeOfDay = computeTimeOfDayPattern(
            totalEntries = totalEntries,
            zoneId = zoneId,
            counts = todCounts,
            sums = todSums,
            firstCounts = todFirstCounts,
            firstSums = todFirstSums,
            secondCounts = todSecondCounts,
            secondSums = todSecondSums,
        )

        // d) Writing rhythm patterns
        val writingRhythm = computeWritingRhythmPattern(
            byWeek = byWeek,
            byDay = byDay,
            totalEntries = totalEntries,
        )

        // e) Recovery pattern
        val sortedDays = byDay.values.sortedBy { it.epochDay }
        val recovery = computeRecoveryPattern(
            sortedDays = sortedDays,
            totalEntries = totalEntries,
        )

        // f) This month vs last month
        val monthComparison = MonthComparisonPattern(
            currentMonth = currentMonth,
            previousMonth = previousMonth,
            currentAvgMood = if (currentMonthEntries > 0) currentMonthMoodSum.toDouble() / currentMonthEntries else null,
            previousAvgMood = if (previousMonthEntries > 0) previousMonthMoodSum.toDouble() / previousMonthEntries else null,
            currentDaysWritten = currentMonthDays.size,
            previousDaysWritten = previousMonthDays.size,
            currentEntries = currentMonthEntries,
            previousEntries = previousMonthEntries,
            totalRatedEntries = currentMonthEntries + previousMonthEntries,
            confidence = if (currentMonthEntries >= PatternThresholds.STEADY_MIN_GROUP_ENTRIES &&
                previousMonthEntries >= PatternThresholds.STEADY_MIN_GROUP_ENTRIES
            ) {
                PatternConfidence.STEADY_PATTERN
            } else {
                PatternConfidence.EARLY_SIGNAL
            },
        )

        val maxConsecutiveLow = computeMaxConsecutiveLowDays(sortedDays)
        return PatternsReport(
            hasEnoughData = true,
            ratedEntryCount = totalEntries,
            ratedDistinctDays = distinctDays,
            tagLifts = tagLifts,
            tagWeighs = tagWeighs,
            weekdays = weekdays,
            timeOfDay = timeOfDay,
            writingRhythm = writingRhythm,
            recovery = recovery,
            monthComparison = monthComparison,
            showGentleSupportNote = maxConsecutiveLow >= PatternThresholds.SUPPORT_NOTE_CONSECUTIVE_DAYS,
            consecutiveLowDays = maxConsecutiveLow,
            computedForDate = today,
            zoneId = zoneId.id,
            weekStart = weekStart,
        )
    }

    fun timeOfDayBucketForHour(hour: Int): TimeOfDayBucketKind = when (hour) {
        in 5..11 -> TimeOfDayBucketKind.MORNING
        in 12..16 -> TimeOfDayBucketKind.AFTERNOON
        in 17..20 -> TimeOfDayBucketKind.EVENING
        else -> TimeOfDayBucketKind.NIGHT
    }

    private fun timeOfDayIndex(hour: Int): Int = when (hour) {
        in 5..11 -> 0 // MORNING
        in 12..16 -> 1 // AFTERNOON
        in 17..20 -> 2 // EVENING
        else -> 3 // NIGHT
    }

    private fun computeTagPatterns(
        valid: List<RatedPatternEntryRow>,
        entryIndexById: Map<Long, Int>,
        tagLinks: List<RatedEntryTagRow>,
        halfSplit: Int,
        totalEntries: Int,
        totalMoodSum: Long,
        firstHalfCount: Int,
        firstHalfMoodSum: Long,
        secondHalfCount: Int,
        secondHalfMoodSum: Long,
    ): Pair<List<TagMoodPattern>, List<TagMoodPattern>> {
        if (tagLinks.isEmpty()) return emptyList<TagMoodPattern>() to emptyList()
        val accums = HashMap<Long, TagAccum>(64)
        var sortedLinks = tagLinks
        for (i in 1 until tagLinks.size) {
            if (tagLinks[i].entryId < tagLinks[i - 1].entryId) {
                sortedLinks = tagLinks.sortedBy { it.entryId }
                break
            }
        }
        var lastEntryId = Long.MIN_VALUE
        val seenTagsForEntry = HashSet<Long>(8)
        for (link in sortedLinks) {
            val idx = entryIndexById[link.entryId] ?: continue
            if (link.entryId != lastEntryId) {
                lastEntryId = link.entryId
                seenTagsForEntry.clear()
            }
            if (!seenTagsForEntry.add(link.tagId)) continue
            val mood = valid[idx].mood.toLong()
            val acc = accums.getOrPut(link.tagId) {
                TagAccum(link.tagId, link.name, link.normalizedName)
            }
            acc.totalCount++
            acc.totalSum += mood
            if (idx < halfSplit) {
                acc.firstCount++
                acc.firstSum += mood
            } else {
                acc.secondCount++
                acc.secondSum += mood
            }
        }

        val lifts = ArrayList<TagMoodPattern>()
        val weighs = ArrayList<TagMoodPattern>()
        for (acc in accums.values) {
            val withCount = acc.totalCount
            val withoutCount = totalEntries - withCount
            if (withCount < PatternThresholds.MIN_TAG_ENTRIES || withoutCount <= 0) continue

            val withMean = acc.totalSum.toDouble() / withCount.toDouble()
            val withoutMean = (totalMoodSum - acc.totalSum).toDouble() / withoutCount.toDouble()
            val diff = withMean - withoutMean
            if (abs(diff) + 1e-9 < PatternThresholds.MIN_TAG_DIFF) continue

            val direction = if (diff > 0.0) TagPatternDirection.LIFTS else TagPatternDirection.WEIGHS
            val overallSign = if (diff > 0.0) 1 else -1

            val steady = if (withCount >= PatternThresholds.STEADY_MIN_GROUP_ENTRIES &&
                acc.firstCount > 0 && (firstHalfCount - acc.firstCount) > 0 &&
                acc.secondCount > 0 && (secondHalfCount - acc.secondCount) > 0
            ) {
                val firstWith = acc.firstSum.toDouble() / acc.firstCount.toDouble()
                val firstWithout = (firstHalfMoodSum - acc.firstSum).toDouble() / (firstHalfCount - acc.firstCount).toDouble()
                val secondWith = acc.secondSum.toDouble() / acc.secondCount.toDouble()
                val secondWithout = (secondHalfMoodSum - acc.secondSum).toDouble() / (secondHalfCount - acc.secondCount).toDouble()
                val firstSign = signOf(firstWith - firstWithout)
                val secondSign = signOf(secondWith - secondWithout)
                firstSign == overallSign && secondSign == overallSign
            } else {
                false
            }

            val pattern = TagMoodPattern(
                tagId = acc.tagId,
                tagName = acc.name,
                normalizedName = acc.normalizedName,
                direction = direction,
                withTagCount = withCount,
                withoutTagCount = withoutCount,
                withTagMean = withMean,
                withoutTagMean = withoutMean,
                diff = diff,
                confidence = if (steady) PatternConfidence.STEADY_PATTERN else PatternConfidence.EARLY_SIGNAL,
            )
            if (direction == TagPatternDirection.LIFTS) lifts.add(pattern) else weighs.add(pattern)
        }

        val sortedLifts = lifts.sortedWith(
            compareByDescending<TagMoodPattern> { it.diff }
                .thenByDescending { it.withTagCount }
                .thenBy { it.normalizedName },
        ).take(PatternThresholds.MAX_TAGS_PER_DIRECTION)

        val sortedWeighs = weighs.sortedWith(
            compareBy<TagMoodPattern> { it.diff }
                .thenByDescending { it.withTagCount }
                .thenBy { it.normalizedName },
        ).take(PatternThresholds.MAX_TAGS_PER_DIRECTION)

        return sortedLifts to sortedWeighs
    }

    private fun computeWeekdayPattern(
        weekStart: WeekStart,
        totalEntries: Int,
        counts: IntArray,
        sums: LongArray,
        firstCounts: IntArray,
        firstSums: LongArray,
        secondCounts: IntArray,
        secondSums: LongArray,
    ): WeekdayMoodPattern? {
        for (iso in 1..7) {
            if (counts[iso] < PatternThresholds.MIN_WEEKDAY_ENTRIES) return null
        }
        val stats = InsightsCalculator.orderedWeekdays(weekStart).map { iso ->
            WeekdayMoodStat(
                dayOfWeekIso = iso,
                count = counts[iso],
                averageMood = sums[iso].toDouble() / counts[iso].toDouble(),
            )
        }
        val lightest = stats.maxWith(
            compareBy<WeekdayMoodStat> { it.averageMood }
                .thenBy { it.count }
                .thenByDescending { it.dayOfWeekIso },
        )
        val toughest = stats.minWith(
            compareBy<WeekdayMoodStat> { it.averageMood }
                .thenByDescending { it.count }
                .thenBy { it.dayOfWeekIso },
        )
        val isEven = abs(lightest.averageMood - toughest.averageMood) < PatternThresholds.EVEN_MOOD_EPSILON
        val allSteadySize = (1..7).all { counts[it] >= PatternThresholds.STEADY_MIN_GROUP_ENTRIES }
        val steady = if (allSteadySize && !isEven &&
            firstCounts[lightest.dayOfWeekIso] > 0 && firstCounts[toughest.dayOfWeekIso] > 0 &&
            secondCounts[lightest.dayOfWeekIso] > 0 && secondCounts[toughest.dayOfWeekIso] > 0
        ) {
            val fLight = firstSums[lightest.dayOfWeekIso].toDouble() / firstCounts[lightest.dayOfWeekIso]
            val fTough = firstSums[toughest.dayOfWeekIso].toDouble() / firstCounts[toughest.dayOfWeekIso]
            val sLight = secondSums[lightest.dayOfWeekIso].toDouble() / secondCounts[lightest.dayOfWeekIso]
            val sTough = secondSums[toughest.dayOfWeekIso].toDouble() / secondCounts[toughest.dayOfWeekIso]
            fLight > fTough && sLight > sTough
        } else {
            false
        }
        return WeekdayMoodPattern(
            dayStats = stats,
            lightest = lightest,
            toughest = toughest,
            isEven = isEven,
            totalRatedEntries = totalEntries,
            confidence = if (steady) PatternConfidence.STEADY_PATTERN else PatternConfidence.EARLY_SIGNAL,
        )
    }

    private fun computeTimeOfDayPattern(
        totalEntries: Int,
        zoneId: ZoneId,
        counts: IntArray,
        sums: LongArray,
        firstCounts: IntArray,
        firstSums: LongArray,
        secondCounts: IntArray,
        secondSums: LongArray,
    ): TimeOfDayMoodPattern? {
        val kinds = listOf(
            TimeOfDayBucketKind.MORNING,
            TimeOfDayBucketKind.AFTERNOON,
            TimeOfDayBucketKind.EVENING,
            TimeOfDayBucketKind.NIGHT,
        )
        val buckets = kinds.mapIndexed { idx, kind ->
            TimeOfDayBucketStat(
                kind = kind,
                count = counts[idx],
                averageMood = if (counts[idx] >= PatternThresholds.MIN_TIME_OF_DAY_BUCKET_ENTRIES) {
                    sums[idx].toDouble() / counts[idx].toDouble()
                } else {
                    null
                },
            )
        }
        val qualifying = buckets.filter { it.averageMood != null }
        if (qualifying.size < PatternThresholds.MIN_TIME_OF_DAY_BUCKETS) return null

        val highest = qualifying.maxWith(
            compareBy<TimeOfDayBucketStat> { it.averageMood ?: 0.0 }
                .thenBy { it.count }
                .thenByDescending { it.kind.ordinal },
        )
        val lowest = qualifying.minWith(
            compareBy<TimeOfDayBucketStat> { it.averageMood ?: 0.0 }
                .thenByDescending { it.count }
                .thenBy { it.kind.ordinal },
        )
        val isEven = abs((highest.averageMood ?: 0.0) - (lowest.averageMood ?: 0.0)) < PatternThresholds.EVEN_MOOD_EPSILON
        val hiIdx = highest.kind.ordinal
        val loIdx = lowest.kind.ordinal
        val steady = !isEven &&
            counts[hiIdx] >= PatternThresholds.STEADY_MIN_GROUP_ENTRIES &&
            counts[loIdx] >= PatternThresholds.STEADY_MIN_GROUP_ENTRIES &&
            firstCounts[hiIdx] > 0 && firstCounts[loIdx] > 0 &&
            secondCounts[hiIdx] > 0 && secondCounts[loIdx] > 0 &&
            (firstSums[hiIdx].toDouble() / firstCounts[hiIdx] > firstSums[loIdx].toDouble() / firstCounts[loIdx]) &&
            (secondSums[hiIdx].toDouble() / secondCounts[hiIdx] > secondSums[loIdx].toDouble() / secondCounts[loIdx])

        return TimeOfDayMoodPattern(
            buckets = buckets,
            highest = highest,
            lowest = lowest,
            isEven = isEven,
            totalRatedEntries = totalEntries,
            zoneIdLabel = zoneId.id,
            confidence = if (steady) PatternConfidence.STEADY_PATTERN else PatternConfidence.EARLY_SIGNAL,
        )
    }

    private fun computeWritingRhythmPattern(
        byWeek: Map<Long, WeekAccum>,
        byDay: Map<Long, DayAccum>,
        totalEntries: Int,
    ): WritingRhythmPattern? {
        var busyWeeks = 0
        var busyMoodSum = 0L
        var busyMoodCount = 0
        var quieterWeeks = 0
        var quieterMoodSum = 0L
        var quieterMoodCount = 0

        for (week in byWeek.values) {
            if (week.moodCount == 0) continue
            if (week.distinctDays.size >= PatternThresholds.BUSY_WEEK_MIN_DAYS) {
                busyWeeks++
                busyMoodSum += week.moodSum
                busyMoodCount += week.moodCount
            } else {
                quieterWeeks++
                quieterMoodSum += week.moodSum
                quieterMoodCount += week.moodCount
            }
        }

        var lighterEntries = 0
        var lighterWords = 0L
        var tougherEntries = 0
        var tougherWords = 0L
        for (day in byDay.values) {
            if (day.moodCount == 0) continue
            val avg = day.meanMood
            if (avg >= PatternThresholds.LIGHTER_DAY_MIN_MOOD) {
                lighterEntries += day.entryCount
                lighterWords += day.wordSum
            } else if (avg <= PatternThresholds.LOW_MOOD_MAX) {
                tougherEntries += day.entryCount
                tougherWords += day.wordSum
            }
        }

        val hasWeekSplit = busyMoodCount > 0 && quieterMoodCount > 0
        val hasLengthSplit = lighterEntries > 0 && tougherEntries > 0
        if (!hasWeekSplit && !hasLengthSplit) return null

        val steady = (busyMoodCount >= PatternThresholds.STEADY_MIN_GROUP_ENTRIES &&
            quieterMoodCount >= PatternThresholds.STEADY_MIN_GROUP_ENTRIES) ||
            (lighterEntries >= PatternThresholds.STEADY_MIN_GROUP_ENTRIES &&
                tougherEntries >= PatternThresholds.STEADY_MIN_GROUP_ENTRIES)

        return WritingRhythmPattern(
            busyWeekAvgMood = if (busyMoodCount > 0) busyMoodSum.toDouble() / busyMoodCount else null,
            quieterWeekAvgMood = if (quieterMoodCount > 0) quieterMoodSum.toDouble() / quieterMoodCount else null,
            busyWeeksCount = busyWeeks,
            quieterWeeksCount = quieterWeeks,
            lighterDayAvgWords = if (lighterEntries > 0) lighterWords.toDouble() / lighterEntries else null,
            tougherDayAvgWords = if (tougherEntries > 0) tougherWords.toDouble() / tougherEntries else null,
            lighterDaysEntriesCount = lighterEntries,
            tougherDaysEntriesCount = tougherEntries,
            totalRatedEntries = totalEntries,
            confidence = if (steady) PatternConfidence.STEADY_PATTERN else PatternConfidence.EARLY_SIGNAL,
        )
    }

    private fun computeRecoveryPattern(
        sortedDays: List<DayAccum>,
        totalEntries: Int,
    ): RecoveryPattern? {
        if (sortedDays.isEmpty()) return null
        val episodes = ArrayList<Int>()
        var inEpisode = false
        var startEpochDay = 0L

        for (day in sortedDays) {
            val mean = day.meanMood
            if (!inEpisode && mean <= PatternThresholds.LOW_MOOD_MAX) {
                inEpisode = true
                startEpochDay = day.epochDay
            } else if (inEpisode && mean >= PatternThresholds.RECOVERED_MOOD_MIN) {
                val days = (day.epochDay - startEpochDay).toInt()
                if (days > 0) episodes.add(days)
                inEpisode = false
            }
        }
        if (episodes.size < PatternThresholds.MIN_RECOVERY_EPISODES) return null

        val avg = episodes.average()
        val shortest = episodes.minOrNull() ?: 0
        val longest = episodes.maxOrNull() ?: 0
        val steady = if (episodes.size >= PatternThresholds.STEADY_MIN_GROUP_ENTRIES) {
            val half = episodes.size / 2
            val firstAvg = episodes.subList(0, half).average()
            val secondAvg = episodes.subList(half, episodes.size).average()
            abs(firstAvg - secondAvg) <= 1.5
        } else {
            false
        }
        return RecoveryPattern(
            averageDays = avg,
            episodeCount = episodes.size,
            shortestDays = shortest,
            longestDays = longest,
            recentEpisodeDays = episodes.takeLast(12),
            totalRatedEntries = totalEntries,
            confidence = if (steady) PatternConfidence.STEADY_PATTERN else PatternConfidence.EARLY_SIGNAL,
        )
    }

    private fun computeMaxConsecutiveLowDays(byDay: Map<Long, DayAccum>): Int {
        if (byDay.isEmpty()) return 0
        return computeMaxConsecutiveLowDays(byDay.values.sortedBy { it.epochDay })
    }

    private fun computeMaxConsecutiveLowDays(sortedDays: List<DayAccum>): Int {
        var maxRun = 0
        var run = 0
        var prevEpoch = Long.MIN_VALUE
        for (day in sortedDays) {
            if (day.moodCount > 0 && day.meanMood <= PatternThresholds.LOW_MOOD_MAX) {
                run = if (prevEpoch != Long.MIN_VALUE && day.epochDay == prevEpoch + 1L) run + 1 else 1
                if (run > maxRun) maxRun = run
                prevEpoch = day.epochDay
            } else {
                run = 0
                prevEpoch = Long.MIN_VALUE
            }
        }
        return maxRun
    }

    private fun signOf(value: Double): Int = when {
        value > 0.0 -> 1
        value < 0.0 -> -1
        else -> 0
    }

    private fun compareEntryOrder(
        dateA: String,
        createdA: Long,
        idA: Long,
        dateB: String,
        createdB: Long,
        idB: Long,
    ): Int {
        val dc = dateA.compareTo(dateB)
        if (dc != 0) return dc
        val cc = createdA.compareTo(createdB)
        if (cc != 0) return cc
        return idA.compareTo(idB)
    }
}
