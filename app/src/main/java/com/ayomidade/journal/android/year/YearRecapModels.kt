package com.ayomidade.journal.android.year

import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Mood

/**
 * Single day cell in the Year in Pixels grid.
 * Holds only aggregate statistics for a calendar day; never entry text, titles, or tags.
 */
data class YearPixelDay(
    val date: CalendarDate,
    val entryCount: Int,
    val moodCount: Int,
    val averageMood: Double?,
    val isToday: Boolean,
    val isFuture: Boolean,
) {
    val moodStep: Int?
        get() = YearPixelPalette.stepFor(averageMood)

    val mood: Mood?
        get() = YearPixelPalette.moodForStep(moodStep)

    val hasEntries: Boolean
        get() = entryCount > 0

    val hasEntriesWithoutMood: Boolean
        get() = entryCount > 0 && moodStep == null

    val glyph: MoodPixelGlyph
        get() = YearPixelPalette.glyphFor(averageMood, hasEntriesWithoutMood)
}

/**
 * High-level yearly summary displayed on the Year screen.
 */
data class YearSummary(
    val year: Int,
    val daysWritten: Int,
    val totalEntries: Int,
    val mostCommonMood: Mood?,
    /** Month number 1..12 with the highest average mood among months with rated entries. */
    val lightestMonth: Int?,
    val longestStreakDays: Int,
) {
    val isEmpty: Boolean
        get() = totalEntries == 0
}

data class YearInPixelsData(
    val year: Int,
    val isLeapYear: Boolean,
    val days: List<YearPixelDay>,
    val summary: YearSummary,
    val availableYears: List<Int>,
) {
    val dayCount: Int
        get() = days.size

    fun daysForMonth(month: Int): List<YearPixelDay> =
        days.filter { it.date.month == month }
}

/**
 * Privacy-by-construction model for Year in Review slides.
 * Strictly cannot hold entry titles, bodies, tags, attachments, vault data, or letter text.
 */
data class YearReviewData(
    val year: Int,
    val daysWritten: Int,
    val entryCount: Int,
    val longestStreakDays: Int,
    val lightestMonth: Int?,
    val mostConsistentWeekdayIso: Int?,
    /** 12 entries (index 0 = January .. 11 = December) with average mood 1.0..5.0 or null. */
    val monthlyMoodTrend: List<Double?>,
    val lettersOpenedCount: Int,
    val backupsMadeCount: Int,
    val pixelSteps: List<Int?>,
    val dayHasUnratedEntry: List<Boolean>,
    val averageMoodOverall: Double?,
) {
    val isEmpty: Boolean
        get() = entryCount == 0
}

enum class RecapCardFormat(
    val widthPx: Int,
    val heightPx: Int,
) {
    STORY_1080X1920(widthPx = 1080, heightPx = 1920),
    SQUARE_1080X1080(widthPx = 1080, heightPx = 1080),
}

/**
 * Exact user checklist for the shareable recap card.
 * Defaults: pixel grid, days written, longest streak, and footer ON;
 * average mood numbers and entry counts OFF.
 */
data class RecapCardOptions(
    val format: RecapCardFormat = RecapCardFormat.STORY_1080X1920,
    val showPixelGrid: Boolean = true,
    val showDaysWritten: Boolean = true,
    val showLongestStreak: Boolean = true,
    val showAverageMood: Boolean = false,
    val showEntryCounts: Boolean = false,
    val showFooter: Boolean = true,
) {
    val hasAnyContentSelected: Boolean
        get() = showPixelGrid || showDaysWritten || showLongestStreak || showAverageMood || showEntryCounts
}

/**
 * Privacy-by-construction input passed to the shareable card renderer and live preview.
 * Structurally incapable of storing journal text, titles, tags, attachments, vault, or letter content.
 */
data class RecapCardData(
    val year: Int,
    val daysInYear: Int,
    val monthLengths: List<Int>,
    /** One nullable mood step (1..5) per day of the year (365 or 366 items). */
    val dayMoodSteps: List<Int?>,
    /** One boolean per day indicating an entry without a recorded mood. */
    val dayHasUnratedEntry: List<Boolean>,
    val daysWritten: Int,
    val longestStreakDays: Int,
    val averageMoodOverall: Double?,
    val entryCount: Int,
) {
    companion object {
        fun fromReview(review: YearReviewData): RecapCardData {
            val isLeap = java.time.Year.isLeap(review.year.toLong())
            val lengths = (1..12).map { month ->
                java.time.YearMonth.of(review.year, month).lengthOfMonth()
            }
            return RecapCardData(
                year = review.year,
                daysInYear = if (isLeap) 366 else 365,
                monthLengths = lengths,
                dayMoodSteps = review.pixelSteps,
                dayHasUnratedEntry = review.dayHasUnratedEntry,
                daysWritten = review.daysWritten,
                longestStreakDays = review.longestStreakDays,
                averageMoodOverall = review.averageMoodOverall,
                entryCount = review.entryCount,
            )
        }
    }
}
