package com.ayomidade.journal.android.letters

import com.ayomidade.journal.android.model.CalendarDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class LetterDomainTest {

    @Test
    fun datePresetsAndLeapDayClamping() {
        val leapDay = CalendarDate(2024, 2, 29)
        assertEquals(CalendarDate(2024, 3, 29), LetterPreset.ONE_MONTH.targetDate(leapDay))
        assertEquals(CalendarDate(2024, 8, 29), LetterPreset.SIX_MONTHS.targetDate(leapDay))
        assertEquals(CalendarDate(2025, 2, 28), LetterPreset.ONE_YEAR.targetDate(leapDay))
        assertEquals(CalendarDate(2029, 2, 28), LetterPreset.FIVE_YEARS.targetDate(leapDay))

        val endOfJan = CalendarDate(2026, 1, 31)
        assertEquals(CalendarDate(2026, 2, 28), LetterPreset.ONE_MONTH.targetDate(endOfJan))
    }

    @Test
    fun dateValidationBoundsAndPostponeNeverShortens() {
        val today = CalendarDate(2026, 6, 15)
        assertFalse(LetterDateValidator.isValidNewOpenDate(today, today))
        assertFalse(LetterDateValidator.isValidNewOpenDate(today.plusDays(-1), today))
        assertTrue(LetterDateValidator.isValidNewOpenDate(today.plusDays(1), today))
        assertTrue(LetterDateValidator.isValidNewOpenDate(CalendarDate(2036, 6, 15), today))
        assertFalse(LetterDateValidator.isValidNewOpenDate(CalendarDate(2036, 6, 16), today))

        val sealedUntil = CalendarDate(2026, 8, 1)
        assertFalse(LetterDateValidator.isValidPostponeDate(CalendarDate(2026, 7, 15), sealedUntil, today))
        assertFalse(LetterDateValidator.isValidPostponeDate(sealedUntil, sealedUntil, today))
        assertTrue(LetterDateValidator.isValidPostponeDate(CalendarDate(2026, 8, 2), sealedUntil, today))
        assertEquals(CalendarDate(2026, 8, 2), LetterDateValidator.minPostponeDate(sealedUntil, today))

        val pastOpenDate = CalendarDate(2026, 6, 1)
        assertFalse(LetterDateValidator.isValidPostponeDate(today, pastOpenDate, today))
        assertTrue(LetterDateValidator.isValidPostponeDate(today.plusDays(1), pastOpenDate, today))
        assertEquals(today.plusDays(1), LetterDateValidator.minPostponeDate(pastOpenDate, today))
    }

    @Test
    fun highWaterMarkPreventsClockRollbackFromResealing() {
        val zone = ZoneId.of("America/New_York")
        val day10 = ZonedDateTime.of(2026, 12, 10, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val day5 = ZonedDateTime.of(2026, 12, 5, 12, 0, 0, 0, zone).toInstant().toEpochMilli()

        val effective = LetterStatusEvaluator.effectiveDate(
            nowUtcMillis = day5,
            highWaterMarkUtcMillis = day10,
            zoneId = zone,
        )
        assertEquals(CalendarDate(2026, 12, 10), effective)

        val dueOnDay10 = CalendarDate(2026, 12, 10)
        assertEquals(
            LetterState.READY,
            LetterStatusEvaluator.stateFor(openedAt = null, sealedUntil = dueOnDay10, effectiveDate = effective),
        )
        assertEquals(
            LetterState.SEALED,
            LetterStatusEvaluator.stateFor(openedAt = null, sealedUntil = CalendarDate(2026, 12, 11), effectiveDate = effective),
        )
        assertEquals(
            LetterState.OPENED,
            LetterStatusEvaluator.stateFor(openedAt = day5, sealedUntil = CalendarDate(2030, 1, 1), effectiveDate = effective),
        )
    }

    @Test
    fun effectiveDateAndDaysRemainingAcrossDstBoundary() {
        val zone = ZoneId.of("America/New_York")
        // Spring forward weekend: 2026-03-08
        val beforeDst = Instant.parse("2026-03-07T17:00:00Z").toEpochMilli()
        val eff = LetterStatusEvaluator.effectiveDate(beforeDst, 0L, zone)
        assertEquals(CalendarDate(2026, 3, 7), eff)
        assertEquals(2L, LetterStatusEvaluator.daysRemaining(CalendarDate(2026, 3, 9), eff))
        assertEquals(0L, LetterStatusEvaluator.daysRemaining(CalendarDate(2026, 3, 7), eff))
        assertEquals(0L, LetterStatusEvaluator.daysRemaining(CalendarDate(2026, 3, 1), eff))
    }

    @Test
    fun elapsedSinceReturnsYearsMonthsOrDays() {
        val start = CalendarDate(2025, 1, 15)
        assertEquals(ElapsedSpan(0, ElapsedUnit.DAYS), LetterStatusEvaluator.elapsedSince(start, start))
        assertEquals(ElapsedSpan(10, ElapsedUnit.DAYS), LetterStatusEvaluator.elapsedSince(start, CalendarDate(2025, 1, 25)))
        assertEquals(ElapsedSpan(3, ElapsedUnit.MONTHS), LetterStatusEvaluator.elapsedSince(start, CalendarDate(2025, 4, 15)))
        assertEquals(ElapsedSpan(2, ElapsedUnit.YEARS), LetterStatusEvaluator.elapsedSince(start, CalendarDate(2027, 2, 1)))
    }

    @Test
    fun sanitizeLabelAndPrompts() {
        assertNull(LetterDateValidator.sanitizeLabel(null))
        assertNull(LetterDateValidator.sanitizeLabel("   \n  "))
        assertEquals("For 30th birthday", LetterDateValidator.sanitizeLabel("  For   30th\n  birthday  "))
        assertEquals(LetterConstants.MAX_LABEL_LENGTH, LetterDateValidator.sanitizeLabel("a".repeat(200))!!.length)
        assertEquals(10, LetterPrompts.allPromptResIds.size)
        assertEquals(LetterPrompts.allPromptResIds.first(), LetterPrompts.promptAt(10))
    }
}
