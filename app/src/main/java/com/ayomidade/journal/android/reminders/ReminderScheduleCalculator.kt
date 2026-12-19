package com.ayomidade.journal.android.reminders

import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Pure java.time calculations for next local wall-clock reminder fire times across time-zone and
 * daylight-saving transitions.
 */
object ReminderScheduleCalculator {

    /**
     * Returns the earliest [ZonedDateTime] strictly after [now] matching [hour]:[minute] on one of
     * [daysOfWeek] (ISO 1 = Monday through 7 = Sunday) in [now]'s zone, or null if [daysOfWeek] has
     * no valid days.
     */
    fun nextWritingReminder(
        now: ZonedDateTime,
        hour: Int,
        minute: Int,
        daysOfWeek: Set<Int>,
    ): ZonedDateTime? {
        val validDays = daysOfWeek.filter { it in 1..7 }.toSet()
        if (validDays.isEmpty()) return null
        val targetTime = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        val zone = now.zone
        val today = now.toLocalDate()
        for (offset in 0L..7L) {
            val date = today.plusDays(offset)
            if (date.dayOfWeek.value in validDays) {
                val candidate = ZonedDateTime.of(date, targetTime, zone)
                if (candidate.isAfter(now)) {
                    return candidate
                }
            }
        }
        return null
    }

    /**
     * Returns the earliest daily check time strictly after [now] at [hour]:[minute] in [now]'s zone.
     */
    fun nextBackupReminder(
        now: ZonedDateTime,
        hour: Int = ReminderContract.DEFAULT_BACKUP_HOUR,
        minute: Int = ReminderContract.DEFAULT_BACKUP_MINUTE,
    ): ZonedDateTime {
        val targetTime = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        val zone = now.zone
        val today = now.toLocalDate()
        for (offset in 0L..2L) {
            val candidate = ZonedDateTime.of(today.plusDays(offset), targetTime, zone)
            if (candidate.isAfter(now)) {
                return candidate
            }
        }
        return ZonedDateTime.of(today.plusDays(1), targetTime, zone)
    }

    /**
     * Computes the next single local alarm covering arbitrarily many pending letters.
     * Uses one AlarmManager slot by picking the earliest open date not yet notified today.
     */
    fun nextLetterAlarm(
        now: ZonedDateTime,
        openDatesIso: Set<String>,
        lastNotifiedDateIso: String?,
        hour: Int = ReminderContract.DEFAULT_LETTER_HOUR,
        minute: Int = ReminderContract.DEFAULT_LETTER_MINUTE,
    ): ZonedDateTime? {
        if (openDatesIso.isEmpty()) return null
        val targetTime = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        val zone = now.zone
        val today = now.toLocalDate()
        val todayIso = today.toString()
        val parsedDates = openDatesIso
            .mapNotNull { runCatching { java.time.LocalDate.parse(it.trim()) }.getOrNull() }
            .sorted()
        if (parsedDates.isEmpty()) return null

        val hasDueOrPast = parsedDates.any { !it.isAfter(today) }
        if (hasDueOrPast && lastNotifiedDateIso != todayIso) {
            val todayCandidate = ZonedDateTime.of(today, targetTime, zone)
            return if (todayCandidate.isAfter(now)) {
                todayCandidate
            } else {
                ZonedDateTime.of(today.plusDays(1), targetTime, zone)
            }
        }
        val nextFuture = parsedDates.firstOrNull { it.isAfter(today) } ?: return null
        return ZonedDateTime.of(nextFuture, targetTime, zone)
    }

    /**
     * Returns the next Sunday evening fire time strictly after [now] in [now]'s time zone.
     */
    fun nextWeeklyReviewAlarm(
        now: ZonedDateTime,
        hour: Int = ReminderContract.DEFAULT_WEEKLY_REVIEW_HOUR,
        minute: Int = ReminderContract.DEFAULT_WEEKLY_REVIEW_MINUTE,
    ): ZonedDateTime {
        val targetTime = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        val zone = now.zone
        val today = now.toLocalDate()
        for (offset in 0L..7L) {
            val date = today.plusDays(offset)
            if (date.dayOfWeek == java.time.DayOfWeek.SUNDAY) {
                val candidate = ZonedDateTime.of(date, targetTime, zone)
                if (candidate.isAfter(now)) {
                    return candidate
                }
            }
        }
        return ZonedDateTime.of(today.plusDays(7), targetTime, zone)
    }

    /**
     * Returns the next 20 December local wall-clock fire time strictly after [now].
     */
    fun nextYearRecapAlarm(
        now: ZonedDateTime,
        hour: Int = ReminderContract.DEFAULT_YEAR_RECAP_HOUR,
        minute: Int = ReminderContract.DEFAULT_YEAR_RECAP_MINUTE,
    ): ZonedDateTime {
        val targetTime = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        val zone = now.zone
        val thisYearDec20 = ZonedDateTime.of(
            java.time.LocalDate.of(now.year, 12, 20),
            targetTime,
            zone,
        )
        return if (thisYearDec20.isAfter(now)) {
            thisYearDec20
        } else {
            ZonedDateTime.of(
                java.time.LocalDate.of(now.year + 1, 12, 20),
                targetTime,
                zone,
            )
        }
    }
}
