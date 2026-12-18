package com.ayomidade.journal.android.patterns

import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.JournalYearMonth
import com.ayomidade.journal.android.model.WeekStart
import com.ayomidade.journal.android.prompts.WritingPrompt

enum class PatternType(val storageKey: String) {
    TAGS("tags"),
    WEEKDAYS("weekdays"),
    TIME_OF_DAY("time_of_day"),
    WRITING_RHYTHM("writing_rhythm"),
    RECOVERY("recovery"),
    MONTH_COMPARISON("month_comparison");

    companion object {
        fun fromStorage(raw: String?): PatternType? {
            if (raw.isNullOrBlank()) return null
            val clean = raw.trim().lowercase()
            return entries.firstOrNull { it.storageKey == clean }
        }
    }
}

enum class PatternConfidence {
    EARLY_SIGNAL,
    STEADY_PATTERN,
}

enum class TagPatternDirection {
    LIFTS,
    WEIGHS,
}

enum class TimeOfDayBucketKind(val storageKey: String) {
    MORNING("morning"),
    AFTERNOON("afternoon"),
    EVENING("evening"),
    NIGHT("night"),
}

data class PatternsRevision(
    val entryCount: Int = 0,
    val maxUpdatedAt: Long? = null,
    val moodSum: Long = 0L,
    val tagLinkCount: Int = 0,
    val tagCount: Int = 0,
)

data class RatedPatternEntryRow(
    val id: Long,
    val entryDate: String,
    val createdAt: Long,
    val mood: Int,
    val title: String,
    val body: String,
)

data class RatedEntryTagRow(
    val entryId: Long,
    val tagId: Long,
    val name: String,
    val normalizedName: String,
)

data class WeeklyReviewEntryRow(
    val id: Long,
    val entryDate: String,
    val mood: Int,
)

data class WeeklyReviewTagRow(
    val entryId: Long,
    val name: String,
    val normalizedName: String,
)

data class TagMoodPattern(
    val tagId: Long,
    val tagName: String,
    val normalizedName: String,
    val direction: TagPatternDirection,
    val withTagCount: Int,
    val withoutTagCount: Int,
    val withTagMean: Double,
    val withoutTagMean: Double,
    val diff: Double,
    val confidence: PatternConfidence,
)

data class WeekdayMoodStat(
    /** ISO day of week: 1 = Monday through 7 = Sunday. */
    val dayOfWeekIso: Int,
    val count: Int,
    val averageMood: Double,
)

data class WeekdayMoodPattern(
    val dayStats: List<WeekdayMoodStat>,
    val lightest: WeekdayMoodStat,
    val toughest: WeekdayMoodStat,
    val isEven: Boolean,
    val totalRatedEntries: Int,
    val confidence: PatternConfidence,
)

data class TimeOfDayBucketStat(
    val kind: TimeOfDayBucketKind,
    val count: Int,
    val averageMood: Double?,
)

data class TimeOfDayMoodPattern(
    val buckets: List<TimeOfDayBucketStat>,
    val highest: TimeOfDayBucketStat?,
    val lowest: TimeOfDayBucketStat?,
    val isEven: Boolean,
    val totalRatedEntries: Int,
    val zoneIdLabel: String,
    val confidence: PatternConfidence,
)

data class WritingRhythmPattern(
    val busyWeekAvgMood: Double?,
    val quieterWeekAvgMood: Double?,
    val busyWeeksCount: Int,
    val quieterWeeksCount: Int,
    val lighterDayAvgWords: Double?,
    val tougherDayAvgWords: Double?,
    val lighterDaysEntriesCount: Int,
    val tougherDaysEntriesCount: Int,
    val totalRatedEntries: Int,
    val confidence: PatternConfidence,
)

data class RecoveryPattern(
    val averageDays: Double,
    val episodeCount: Int,
    val shortestDays: Int,
    val longestDays: Int,
    val recentEpisodeDays: List<Int>,
    val totalRatedEntries: Int,
    val confidence: PatternConfidence,
)

data class MonthComparisonPattern(
    val currentMonth: JournalYearMonth,
    val previousMonth: JournalYearMonth,
    val currentAvgMood: Double?,
    val previousAvgMood: Double?,
    val currentDaysWritten: Int,
    val previousDaysWritten: Int,
    val currentEntries: Int,
    val previousEntries: Int,
    val totalRatedEntries: Int,
    val confidence: PatternConfidence,
)

data class PatternsReport(
    val hasEnoughData: Boolean = false,
    val ratedEntryCount: Int = 0,
    val ratedDistinctDays: Int = 0,
    val minRatedEntriesRequired: Int = PatternThresholds.MIN_RATED_ENTRIES,
    val minRatedDaysRequired: Int = PatternThresholds.MIN_RATED_DAYS,
    val tagLifts: List<TagMoodPattern> = emptyList(),
    val tagWeighs: List<TagMoodPattern> = emptyList(),
    val weekdays: WeekdayMoodPattern? = null,
    val timeOfDay: TimeOfDayMoodPattern? = null,
    val writingRhythm: WritingRhythmPattern? = null,
    val recovery: RecoveryPattern? = null,
    val monthComparison: MonthComparisonPattern? = null,
    val showGentleSupportNote: Boolean = false,
    val consecutiveLowDays: Int = 0,
    val computedForDate: CalendarDate? = null,
    val zoneId: String = "",
    val weekStart: WeekStart = WeekStart.MONDAY,
) {
    fun hasAnyVisiblePattern(hiddenTypes: Set<PatternType>): Boolean {
        if (!hasEnoughData) return false
        if (PatternType.TAGS !in hiddenTypes && (tagLifts.isNotEmpty() || tagWeighs.isNotEmpty())) return true
        if (PatternType.WEEKDAYS !in hiddenTypes && weekdays != null) return true
        if (PatternType.TIME_OF_DAY !in hiddenTypes && timeOfDay != null) return true
        if (PatternType.WRITING_RHYTHM !in hiddenTypes && writingRhythm != null) return true
        if (PatternType.RECOVERY !in hiddenTypes && recovery != null) return true
        if (PatternType.MONTH_COMPARISON !in hiddenTypes && monthComparison != null) return true
        return false
    }
}

data class WeeklyLightestDay(
    val date: CalendarDate,
    val averageMood: Double,
    val entryCount: Int,
)

data class WeeklyTopTag(
    val name: String,
    val normalizedName: String,
    val entryCount: Int,
)

data class WeeklyReviewData(
    val weekStart: CalendarDate,
    val weekEnd: CalendarDate,
    val isCurrentWeek: Boolean,
    val isPartialWeek: Boolean,
    val daysWritten: Int,
    val totalDaysInRange: Int,
    val entryCount: Int,
    val ratedEntryCount: Int,
    val averageMood: Double?,
    val previousWeekAverageMood: Double?,
    val moodDelta: Double?,
    val lightestDay: WeeklyLightestDay?,
    val topTag: WeeklyTopTag?,
    val reflectionPrompt: WritingPrompt,
) {
    val isEmpty: Boolean
        get() = entryCount == 0
}

data class WeeklyReviewHistory(
    val weeks: List<WeeklyReviewData> = emptyList(),
) {
    val currentWeek: WeeklyReviewData?
        get() = weeks.firstOrNull()
}

object PatternThresholds {
    const val MIN_RATED_ENTRIES = 20
    const val MIN_RATED_DAYS = 14
    const val MIN_TAG_ENTRIES = 5
    const val MIN_TAG_DIFF = 0.4
    const val MAX_TAGS_PER_DIRECTION = 3
    const val MIN_WEEKDAY_ENTRIES = 3
    const val MIN_TIME_OF_DAY_BUCKET_ENTRIES = 3
    const val MIN_TIME_OF_DAY_BUCKETS = 2
    const val MIN_RECOVERY_EPISODES = 5
    const val STEADY_MIN_GROUP_ENTRIES = 12
    const val BUSY_WEEK_MIN_DAYS = 4
    const val LOW_MOOD_MAX = 2.0
    const val RECOVERED_MOOD_MIN = 3.0
    const val LIGHTER_DAY_MIN_MOOD = 4.0
    const val SUPPORT_NOTE_CONSECUTIVE_DAYS = 7
    const val WEEKLY_HISTORY_COUNT = 12
    const val EVEN_MOOD_EPSILON = 0.05
}
