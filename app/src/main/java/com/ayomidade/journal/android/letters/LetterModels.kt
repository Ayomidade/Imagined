package com.ayomidade.journal.android.letters

import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.JournalEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class EntryKind(val storageValue: String) {
    ENTRY("ENTRY"),
    LETTER("LETTER");

    companion object {
        fun fromStorage(value: String?): EntryKind =
            entries.firstOrNull { it.storageValue == value } ?: ENTRY

        fun isValidStorage(value: String?): Boolean =
            value == ENTRY.storageValue || value == LETTER.storageValue
    }
}

enum class LetterState {
    SEALED,
    READY,
    OPENED,
}

enum class LetterPreset {
    ONE_MONTH,
    SIX_MONTHS,
    ONE_YEAR,
    FIVE_YEARS;

    fun targetDate(today: CalendarDate): CalendarDate {
        val local = LocalDate.of(today.year, today.month, today.day)
        val target = when (this) {
            ONE_MONTH -> local.plusMonths(1)
            SIX_MONTHS -> local.plusMonths(6)
            ONE_YEAR -> local.plusYears(1)
            FIVE_YEARS -> local.plusYears(5)
        }
        return CalendarDate(target.year, target.monthValue, target.dayOfMonth)
    }
}

data class LetterSummaryCounts(
    val sealedCount: Int = 0,
    val readyCount: Int = 0,
    val openedCount: Int = 0,
) {
    val totalCount: Int get() = sealedCount + readyCount + openedCount
}

data class LetterItem(
    val id: Long,
    val uuid: String,
    val entryDate: CalendarDate,
    val sealedUntil: CalendarDate,
    val sealedAt: Long?,
    val openedAt: Long?,
    val openedEarly: Boolean,
    val label: String?,
    val state: LetterState,
    val daysRemaining: Long,
    val updatedAt: Long,
)

enum class ElapsedUnit {
    DAYS,
    MONTHS,
    YEARS,
}

data class ElapsedSpan(
    val amount: Int,
    val unit: ElapsedUnit,
)

object LetterConstants {
    const val EARLY_OPEN_PHRASE = "I want to open this letter early"
    const val DELETE_PHRASE = "DELETE"
    const val EARLY_OPEN_WAIT_SECONDS = 10
    const val MAX_YEARS_AHEAD = 10L
    const val MAX_LABEL_LENGTH = 80
    const val DEFAULT_NOTIFICATION_HOUR = 9
    const val DEFAULT_NOTIFICATION_MINUTE = 0
}

/**
 * Validates dates for creating and postponing letters using plain calendar dates so DST and
 * time-zone offsets never shift a letter's open day.
 */
object LetterDateValidator {

    fun minOpenDate(today: CalendarDate): CalendarDate = today.plusDays(1)

    fun maxOpenDate(baseDate: CalendarDate): CalendarDate {
        val local = LocalDate.of(baseDate.year, baseDate.month, baseDate.day)
            .plusYears(LetterConstants.MAX_YEARS_AHEAD)
        return CalendarDate(local.year, local.monthValue, local.dayOfMonth)
    }

    fun isValidNewOpenDate(candidate: CalendarDate, today: CalendarDate): Boolean {
        val min = minOpenDate(today)
        val max = maxOpenDate(today)
        return candidate >= min && candidate <= max
    }

    /**
     * Postponing can only move a letter's open date strictly later, never earlier, and at most
     * 10 years beyond today.
     */
    fun isValidPostponeDate(
        candidate: CalendarDate,
        currentSealedUntil: CalendarDate,
        today: CalendarDate,
    ): Boolean {
        val floor = if (currentSealedUntil >= today) currentSealedUntil else today
        val max = maxOpenDate(today)
        return candidate > floor && candidate <= max
    }

    fun minPostponeDate(currentSealedUntil: CalendarDate, today: CalendarDate): CalendarDate {
        val floor = if (currentSealedUntil >= today) currentSealedUntil else today
        return floor.plusDays(1)
    }

    fun sanitizeLabel(raw: String?): String? {
        val trimmed = raw?.trim()?.replace(Regex("\\s+"), " ").orEmpty()
        if (trimmed.isEmpty()) return null
        return trimmed.take(LetterConstants.MAX_LABEL_LENGTH)
    }
}

/**
 * Monotonic evaluator for letter state. Uses device local date combined with a persisted UTC
 * high-water mark so rolling the phone clock backwards never re-seals a letter that already
 * became ready or opened.
 */
object LetterStatusEvaluator {

    fun effectiveDate(
        nowUtcMillis: Long,
        highWaterMarkUtcMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): CalendarDate {
        val monotonicMillis = maxOf(nowUtcMillis, highWaterMarkUtcMillis)
        val local = Instant.ofEpochMilli(monotonicMillis).atZone(zoneId).toLocalDate()
        return CalendarDate(local.year, local.monthValue, local.dayOfMonth)
    }

    fun stateFor(
        openedAt: Long?,
        sealedUntil: CalendarDate?,
        effectiveDate: CalendarDate,
    ): LetterState {
        if (openedAt != null) return LetterState.OPENED
        if (sealedUntil == null || sealedUntil <= effectiveDate) return LetterState.READY
        return LetterState.SEALED
    }

    fun daysRemaining(
        sealedUntil: CalendarDate,
        effectiveDate: CalendarDate,
    ): Long {
        if (sealedUntil <= effectiveDate) return 0L
        val start = LocalDate.of(effectiveDate.year, effectiveDate.month, effectiveDate.day)
        val end = LocalDate.of(sealedUntil.year, sealedUntil.month, sealedUntil.day)
        return ChronoUnit.DAYS.between(start, end).coerceAtLeast(0L)
    }

    fun elapsedSince(
        writtenDate: CalendarDate,
        referenceDate: CalendarDate,
    ): ElapsedSpan {
        val start = LocalDate.of(writtenDate.year, writtenDate.month, writtenDate.day)
        val end = LocalDate.of(referenceDate.year, referenceDate.month, referenceDate.day)
        if (!end.isAfter(start)) return ElapsedSpan(0, ElapsedUnit.DAYS)
        val years = ChronoUnit.YEARS.between(start, end)
        if (years >= 1L) return ElapsedSpan(years.toInt(), ElapsedUnit.YEARS)
        val months = ChronoUnit.MONTHS.between(start, end)
        if (months >= 1L) return ElapsedSpan(months.toInt(), ElapsedUnit.MONTHS)
        val days = ChronoUnit.DAYS.between(start, end).coerceAtLeast(1L)
        return ElapsedSpan(days.toInt(), ElapsedUnit.DAYS)
    }

    fun isUnopenedLetter(entry: JournalEntry): Boolean =
        entry.kind == EntryKind.LETTER && entry.openedAt == null

    fun isUnopenedLetter(kind: String, openedAt: Long?): Boolean =
        kind == EntryKind.LETTER.storageValue && openedAt == null

    fun summarize(
        items: List<LetterItem>,
    ): LetterSummaryCounts {
        var sealed = 0
        var ready = 0
        var opened = 0
        for (item in items) {
            when (item.state) {
                LetterState.SEALED -> sealed++
                LetterState.READY -> ready++
                LetterState.OPENED -> opened++
            }
        }
        return LetterSummaryCounts(sealedCount = sealed, readyCount = ready, openedCount = opened)
    }
}
