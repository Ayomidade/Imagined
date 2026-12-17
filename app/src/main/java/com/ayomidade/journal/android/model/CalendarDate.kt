package com.ayomidade.journal.android.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Plain calendar date stored as an ISO yyyy-MM-dd string, independent of timestamps or time zones.
 */
data class CalendarDate(
    val year: Int,
    val month: Int, // 1..12
    val day: Int,   // 1..31
) : Comparable<CalendarDate> {

    init {
        require(month in 1..12) { "Month must be 1..12, was $month" }
        require(day in 1..31) { "Day must be 1..31, was $day" }
    }

    fun toIsoString(): String =
        String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

    /**
     * Converts to UTC midnight epoch millis for Material 3 DatePicker without shifting the calendar day.
     */
    fun toUtcStartOfDayMillis(): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
            clear()
            set(year, month - 1, day, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun previousDay(): CalendarDate {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
            clear()
            set(year, month - 1, day)
            add(Calendar.DAY_OF_MONTH, -1)
        }
        return CalendarDate(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1,
            day = cal.get(Calendar.DAY_OF_MONTH),
        )
    }

    override fun compareTo(other: CalendarDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    /** Formats a localized heading such as "Thursday, Dec 17" (or with year if different from reference). */
    fun formatHeader(
        referenceToday: CalendarDate = today(),
        todayLabel: String = "Today",
        yesterdayLabel: String = "Yesterday",
        locale: Locale = Locale.getDefault(),
    ): String {
        return when (this) {
            referenceToday -> todayLabel
            referenceToday.previousDay() -> yesterdayLabel
            else -> {
                val pattern = if (year == referenceToday.year) "EEEE, MMM d" else "EEEE, MMM d, yyyy"
                formatWithPattern(pattern, locale)
            }
        }
    }

    fun formatFull(locale: Locale = Locale.getDefault()): String =
        formatWithPattern("EEEE, MMMM d, yyyy", locale)

    fun formatShort(
        referenceToday: CalendarDate = today(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val pattern = if (year == referenceToday.year) "EEE, MMM d" else "MMM d, yyyy"
        return formatWithPattern(pattern, locale)
    }

    private fun formatWithPattern(pattern: String, locale: Locale): String {
        val utc = TimeZone.getTimeZone("UTC")
        val formatter = SimpleDateFormat(pattern, locale).apply {
            timeZone = utc
        }
        return formatter.format(toUtcStartOfDayMillis())
    }

    companion object {
        private val ISO_REGEX = Regex("""^(\d{4})-(\d{2})-(\d{2})$""")

        fun today(): CalendarDate {
            val cal = Calendar.getInstance()
            return CalendarDate(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH),
            )
        }

        fun parse(iso: String): CalendarDate {
            val match = ISO_REGEX.matchEntire(iso.trim())
                ?: throw IllegalArgumentException("Expected ISO date yyyy-MM-dd, got: $iso")
            val y = match.groupValues[1].toInt()
            val m = match.groupValues[2].toInt()
            val d = match.groupValues[3].toInt()
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
                isLenient = false
                clear()
                set(y, m - 1, d)
            }
            // Triggers strict calendar validation (rejects e.g. 2026-02-30).
            return CalendarDate(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH),
            )
        }

        fun parseOrToday(iso: String): CalendarDate = runCatching { parse(iso) }.getOrElse { today() }

        fun fromUtcMillis(millis: Long): CalendarDate {
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
                timeInMillis = millis
            }
            return CalendarDate(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH),
            )
        }
    }
}

fun formatTimeOfDay(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
    val formatter = SimpleDateFormat("h:mm a", locale)
    return formatter.format(epochMillis)
}

fun formatRelativeDateTime(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
    val formatter = SimpleDateFormat("MMM d, h:mm a", locale)
    return formatter.format(epochMillis)
}

fun formatBackupDateTime(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
    val formatter = SimpleDateFormat("MMM d, yyyy, h:mm a", locale)
    return formatter.format(epochMillis)
}

fun CalendarDate.formatMedium(locale: Locale = Locale.getDefault()): String {
    val utc = TimeZone.getTimeZone("UTC")
    val formatter = SimpleDateFormat("MMM d, yyyy", locale).apply {
        timeZone = utc
    }
    return formatter.format(toUtcStartOfDayMillis())
}
