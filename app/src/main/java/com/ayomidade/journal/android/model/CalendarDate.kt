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

    fun previousDay(): CalendarDate = plusDays(-1)

    fun plusDays(days: Long): CalendarDate {
        val local = java.time.LocalDate.of(year, month, day).plusDays(days)
        return CalendarDate(local.year, local.monthValue, local.dayOfMonth)
    }

    fun minusDays(days: Long): CalendarDate = plusDays(-days)

    /** ISO day of week: 1 = Monday through 7 = Sunday. */
    fun dayOfWeekIso(): Int = java.time.LocalDate.of(year, month, day).dayOfWeek.value

    fun toYearMonth(): JournalYearMonth = JournalYearMonth(year, month)

    fun firstDayOfYear(): CalendarDate = CalendarDate(year, 1, 1)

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

    /** Formats a localized day and full month name such as "12 December" for TalkBack labels. */
    fun formatDayAndMonth(locale: Locale = Locale.getDefault()): String =
        formatWithPattern("d MMMM", locale)

    fun formatShort(
        referenceToday: CalendarDate = today(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val pattern = if (year == referenceToday.year) "EEE, MMM d" else "MMM d, yyyy"
        return formatWithPattern(pattern, locale)
    }

    private fun formatWithPattern(pattern: String, locale: Locale): String {
        val safeLocale = safeFormattingLocale(locale)
        val utc = TimeZone.getTimeZone("UTC")
        val formatter = SimpleDateFormat(pattern, safeLocale).apply {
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

        fun parseOrNull(iso: String?): CalendarDate? = iso?.let { runCatching { parse(it) }.getOrNull() }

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

/**
 * Plain calendar year and month without any time zone or timestamp.
 */
data class JournalYearMonth(
    val year: Int,
    val month: Int, // 1..12
) : Comparable<JournalYearMonth> {

    init {
        require(month in 1..12) { "Month must be 1..12, was $month" }
    }

    fun daysInMonth(): Int = java.time.YearMonth.of(year, month).lengthOfMonth()

    fun firstDay(): CalendarDate = CalendarDate(year, month, 1)

    fun lastDay(): CalendarDate = CalendarDate(year, month, daysInMonth())

    fun plusMonths(delta: Long): JournalYearMonth {
        val next = java.time.YearMonth.of(year, month).plusMonths(delta)
        return JournalYearMonth(next.year, next.monthValue)
    }

    fun monthsUntil(other: JournalYearMonth): Int =
        (other.year - year) * 12 + (other.month - month)

    fun formatMonthYear(locale: Locale = Locale.getDefault()): String {
        val utc = TimeZone.getTimeZone("UTC")
        val formatter = SimpleDateFormat("MMMM yyyy", safeFormattingLocale(locale)).apply {
            timeZone = utc
        }
        return formatter.format(firstDay().toUtcStartOfDayMillis())
    }

    fun formatShortMonth(locale: Locale = Locale.getDefault()): String {
        val utc = TimeZone.getTimeZone("UTC")
        val formatter = SimpleDateFormat("MMM", safeFormattingLocale(locale)).apply {
            timeZone = utc
        }
        return formatter.format(firstDay().toUtcStartOfDayMillis())
    }

    /**
     * Returns leading blank slots followed by each day of the month, padded to full 7-day weeks.
     * Null entries represent empty cells outside this month.
     */
    fun buildMonthCells(weekStart: WeekStart): List<CalendarDate?> {
        val firstIso = firstDay().dayOfWeekIso() // 1=Mon..7=Sun
        val startIso = when (weekStart) {
            WeekStart.MONDAY -> 1
            WeekStart.SUNDAY -> 7
        }
        val leadingBlanks = (firstIso - startIso + 7) % 7
        val totalDays = daysInMonth()
        val cells = ArrayList<CalendarDate?>(leadingBlanks + totalDays + 6)
        repeat(leadingBlanks) { cells.add(null) }
        for (day in 1..totalDays) {
            cells.add(CalendarDate(year, month, day))
        }
        while (cells.size % 7 != 0) {
            cells.add(null)
        }
        return cells
    }

    override fun compareTo(other: JournalYearMonth): Int {
        if (year != other.year) return year.compareTo(other.year)
        return month.compareTo(other.month)
    }

    companion object {
        fun current(): JournalYearMonth = CalendarDate.today().toYearMonth()
    }
}

internal fun safeFormattingLocale(locale: Locale): Locale =
    if (locale.language.equals("pcm", ignoreCase = true)) {
        Locale.forLanguageTag("en-NG")
    } else {
        locale
    }

fun formatTimeOfDay(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
    val formatter = SimpleDateFormat("h:mm a", safeFormattingLocale(locale))
    return formatter.format(epochMillis)
}

fun formatRelativeDateTime(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
    val formatter = SimpleDateFormat("MMM d, h:mm a", safeFormattingLocale(locale))
    return formatter.format(epochMillis)
}

fun formatBackupDateTime(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
    val formatter = SimpleDateFormat("MMM d, yyyy, h:mm a", safeFormattingLocale(locale))
    return formatter.format(epochMillis)
}

fun CalendarDate.formatMedium(locale: Locale = Locale.getDefault()): String {
    val utc = TimeZone.getTimeZone("UTC")
    val formatter = SimpleDateFormat("MMM d, yyyy", safeFormattingLocale(locale)).apply {
        timeZone = utc
    }
    return formatter.format(toUtcStartOfDayMillis())
}
