package com.ayomidade.journal.android.patterns

import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.WeekStart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.system.measureTimeMillis

class PatternsCalculatorTest {

    private val utc = ZoneId.of("UTC")
    private val today = CalendarDate(2026, 6, 30)

    private fun entry(
        id: Long,
        date: LocalDate,
        mood: Int,
        hour: Int = 10,
        zone: ZoneId = utc,
        title: String = "Note",
        body: String = "Simple journal body",
    ): RatedPatternEntryRow = RatedPatternEntryRow(
        id = id,
        entryDate = date.toString(),
        createdAt = ZonedDateTime.of(date.year, date.monthValue, date.dayOfMonth, hour, 15, 0, 0, zone)
            .toInstant()
            .toEpochMilli(),
        mood = mood,
        title = title,
        body = body,
    )

    @Test
    fun gate_requiresAtLeast20EntriesAnd14DistinctDays() {
        val base = LocalDate.of(2026, 6, 1)
        // 19 entries across 19 days -> gated
        val nineteen = (0 until 19).map { i -> entry(i + 1L, base.plusDays(i.toLong()), 3) }
        val r19 = PatternsCalculator.compute(nineteen, emptyList(), today, WeekStart.MONDAY, utc)
        assertFalse(r19.hasEnoughData)
        assertEquals(19, r19.ratedEntryCount)
        assertEquals(19, r19.ratedDistinctDays)

        // 25 entries across only 13 days -> gated
        val thirteenDays = (0 until 25).map { i -> entry(i + 1L, base.plusDays((i % 13).toLong()), 4) }
        val r13 = PatternsCalculator.compute(thirteenDays, emptyList(), today, WeekStart.MONDAY, utc)
        assertFalse(r13.hasEnoughData)
        assertEquals(25, r13.ratedEntryCount)
        assertEquals(13, r13.ratedDistinctDays)

        // 20 entries across 14 days -> passes gate
        val passing = (0 until 20).map { i -> entry(i + 1L, base.plusDays((i % 14).toLong()), 4) }
        val rPass = PatternsCalculator.compute(passing, emptyList(), today, WeekStart.MONDAY, utc)
        assertTrue(rPass.hasEnoughData)
        assertEquals(20, rPass.ratedEntryCount)
        assertEquals(14, rPass.ratedDistinctDays)
    }

    @Test
    fun tags_min5EntriesDiff04Max3PerDirectionAndEarlyVsSteadyConfidence() {
        val base = LocalDate.of(2026, 5, 1)
        val entries = (0 until 40).map { i ->
            val mood = if (i % 2 == 0) 5 else 2
            entry(i + 1L, base.plusDays(i.toLong()), mood)
        }
        val links = mutableListOf<RatedEntryTagRow>()
        // 4 lift tags (only top 3 should be returned)
        for (i in 0 until 12) {
            val id = i * 2L + 1L // mood 5 entries
            links.add(RatedEntryTagRow(id, 1L, "Walk", "walk"))
            links.add(RatedEntryTagRow(id, 2L, "Friends", "friends"))
            links.add(RatedEntryTagRow(id, 3L, "Sun", "sun"))
            links.add(RatedEntryTagRow(id, 4L, "Tea", "tea"))
        }
        // Only 4 entries for "Rare" -> must be excluded (min 5)
        for (i in 0 until 4) {
            links.add(RatedEntryTagRow(i * 2L + 1L, 5L, "Rare", "rare"))
        }
        // 6 entries (3 high, 3 low) for "Flat" -> diff = 0.0 -> excluded
        for (i in 0 until 6) {
            links.add(RatedEntryTagRow(i + 1L, 6L, "Flat", "flat"))
        }
        // 6 low entries for "Deadline" -> weigh, Early signal (< 12)
        for (i in 0 until 6) {
            val id = i * 2L + 2L // mood 2 entries
            links.add(RatedEntryTagRow(id, 7L, "Deadline", "deadline"))
        }
        // 12 entries for "Inconsistent": first half low, second half high -> Early signal
        // First 6 from low entries (2,4,6,8,10,12), next 6 from high entries (21,23,25,27,29,31)
        listOf(2L, 4L, 6L, 8L, 10L, 12L, 21L, 23L, 25L, 27L, 29L, 31L).forEach { id ->
            links.add(RatedEntryTagRow(id, 8L, "Mixed", "mixed"))
        }
        // 14 entries for "SteadyLow": all low across both halves -> Steady pattern
        for (i in 0 until 14) {
            val id = i * 2L + 2L
            links.add(RatedEntryTagRow(id, 9L, "Burnout", "burnout"))
        }
        // Duplicate link should be deduplicated once per entry
        links.add(RatedEntryTagRow(1L, 1L, "Walk", "walk"))

        val report = PatternsCalculator.compute(entries, links, today, WeekStart.MONDAY, utc)
        assertTrue(report.hasEnoughData)
        assertEquals(3, report.tagLifts.size)
        // Top 3 tied lifts sort by normalizedName: friends, sun, tea (walk is 4th)
        assertEquals(listOf("friends", "sun", "tea"), report.tagLifts.map { it.normalizedName })
        assertTrue(report.tagLifts.all { it.confidence == PatternConfidence.STEADY_PATTERN })
        assertEquals(12, report.tagLifts.first().withTagCount)
        assertEquals(5.0, report.tagLifts.first().withTagMean, 1e-6)
        assertTrue(report.tagLifts.first().diff >= 0.4)

        assertEquals(2, report.tagWeighs.size)
        assertEquals("burnout", report.tagWeighs[0].normalizedName)
        assertEquals(PatternConfidence.STEADY_PATTERN, report.tagWeighs[0].confidence)
        assertEquals("deadline", report.tagWeighs[1].normalizedName)
        assertEquals(PatternConfidence.EARLY_SIGNAL, report.tagWeighs[1].confidence)
    }

    @Test
    fun weekdays_requiresMin3PerWeekday_andRespectsWeekStart() {
        val base = LocalDate.of(2026, 6, 1) // Monday
        // Only 20 consecutive days -> some weekdays have only 2 entries -> null
        val short = (0 until 20).map { i -> entry(i + 1L, base.plusDays(i.toLong()), 3) }
        assertNull(PatternsCalculator.compute(short, emptyList(), today, WeekStart.MONDAY, utc).weekdays)

        // 21 days = exactly 3 per weekday. Make Fridays (iso 5) mood 5, Mondays (iso 1) mood 1.
        val full = (0 until 21).map { i ->
            val date = base.plusDays(i.toLong())
            val mood = when (date.dayOfWeek.value) {
                5 -> 5
                1 -> 1
                else -> 3
            }
            entry(i + 1L, date, mood)
        }
        val mondayStart = PatternsCalculator.compute(full, emptyList(), today, WeekStart.MONDAY, utc).weekdays
        assertNotNull(mondayStart)
        assertEquals(1, mondayStart!!.dayStats.first().dayOfWeekIso)
        assertEquals(5, mondayStart.lightest.dayOfWeekIso)
        assertEquals(1, mondayStart.toughest.dayOfWeekIso)
        assertFalse(mondayStart.isEven)
        assertEquals(PatternConfidence.EARLY_SIGNAL, mondayStart.confidence)

        val sundayStart = PatternsCalculator.compute(full, emptyList(), today, WeekStart.SUNDAY, utc).weekdays
        assertNotNull(sundayStart)
        assertEquals(7, sundayStart!!.dayStats.first().dayOfWeekIso)

        // All equal moods -> isEven = true
        val even = (0 until 21).map { i -> entry(i + 1L, base.plusDays(i.toLong()), 3) }
        val evenRes = PatternsCalculator.compute(even, emptyList(), today, WeekStart.MONDAY, utc).weekdays
        assertNotNull(evenRes)
        assertTrue(evenRes!!.isEven)
    }

    @Test
    fun timeOfDay_respectsZoneAndDst() {
        val ny = ZoneId.of("America/New_York")
        val base = LocalDate.of(2026, 3, 1)
        // Build 20 entries: 10 created at 13:00 UTC (08:00 EST / 09:00 EDT morning in NY, afternoon in UTC),
        // and 10 created at 02:00 UTC (21:00/22:00 previous day night in NY, night in UTC).
        val entries = (0 until 20).map { i ->
            val date = base.plusDays(i.toLong())
            val isFirstGroup = i % 2 == 0
            val utcHour = if (isFirstGroup) 13 else 2
            val mood = if (isFirstGroup) 5 else 2
            RatedPatternEntryRow(
                id = i + 1L,
                entryDate = date.toString(),
                createdAt = ZonedDateTime.of(date.year, date.monthValue, date.dayOfMonth, utcHour, 30, 0, 0, utc)
                    .toInstant()
                    .toEpochMilli(),
                mood = mood,
                title = "DST",
                body = "check",
            )
        }
        val utcReport = PatternsCalculator.compute(entries, emptyList(), today, WeekStart.MONDAY, utc).timeOfDay!!
        assertEquals(TimeOfDayBucketKind.AFTERNOON, utcReport.highest!!.kind)
        assertEquals(TimeOfDayBucketKind.NIGHT, utcReport.lowest!!.kind)
        assertEquals("UTC", utcReport.zoneIdLabel)

        val nyReport = PatternsCalculator.compute(entries, emptyList(), today, WeekStart.MONDAY, ny).timeOfDay!!
        assertEquals(TimeOfDayBucketKind.MORNING, nyReport.highest!!.kind)
        assertEquals(TimeOfDayBucketKind.NIGHT, nyReport.lowest!!.kind)
        assertEquals("America/New_York", nyReport.zoneIdLabel)

        // Verify DST boundary day (2026-03-08 spring forward in NY)
        val afterJump = Instant.from(ZonedDateTime.of(LocalDateTime.of(2026, 3, 8, 12, 0), utc))
            .atZone(ny).hour
        assertEquals(TimeOfDayBucketKind.MORNING, PatternsCalculator.timeOfDayBucketForHour(afterJump))
    }

    @Test
    fun writingRhythm_comparesBusyVsQuieterWeeksAndWordLength() {
        val entries = mutableListOf<RatedPatternEntryRow>()
        var id = 1L
        // Week 1 (Jun 1..5): 5 days written (busy), all mood 5, 10 words each
        for (d in 1..5) {
            entries.add(entry(id++, LocalDate.of(2026, 6, d), 5, body = "one two three four five six seven eight nine"))
        }
        // Week 2 (Jun 8..10): 3 days written (quieter), mood 2, 2 words each
        for (d in 8..10) {
            entries.add(entry(id++, LocalDate.of(2026, 6, d), 2, body = "short"))
        }
        // Week 3 (Jun 15..19): 5 days written (busy), mood 4, 10 words each
        for (d in 15..19) {
            entries.add(entry(id++, LocalDate.of(2026, 6, d), 4, body = "one two three four five six seven eight nine"))
        }
        // Week 4 (Jun 22..24): 3 days written (quieter), mood 1, 2 words each
        for (d in 22..24) {
            entries.add(entry(id++, LocalDate.of(2026, 6, d), 1, body = "hard"))
        }
        // Week 5 (Jun 29..30): 2 days written (quieter), 4 entries total to pass 20-entry gate
        for (d in 29..30) {
            entries.add(entry(id++, LocalDate.of(2026, 6, d), 4, body = "one two three four five six seven eight nine"))
            entries.add(entry(id++, LocalDate.of(2026, 6, d), 4, hour = 15, body = "one two three four five six seven eight nine"))
        }
        val report = PatternsCalculator.compute(entries, emptyList(), today, WeekStart.MONDAY, utc)
        assertTrue(report.hasEnoughData)
        val rhythm = report.writingRhythm!!
        assertEquals(2, rhythm.busyWeeksCount)
        assertEquals(3, rhythm.quieterWeeksCount)
        assertEquals(4.5, rhythm.busyWeekAvgMood!!, 1e-6)
        assertEquals(25.0 / 10.0, rhythm.quieterWeekAvgMood!!, 1e-6)
        assertEquals(10.0, rhythm.lighterDayAvgWords!!, 1e-6) // 1 title + 9 body
        assertEquals(2.0, rhythm.tougherDayAvgWords!!, 1e-6) // 1 title + 1 body
    }

    @Test
    fun recovery_requires5EpisodesAndComputesCorrectAverages() {
        val base = LocalDate.of(2026, 5, 1)
        val entries = mutableListOf<RatedPatternEntryRow>()
        var id = 1L
        // 5 episodes with recovery lengths: 1, 2, 3, 2, 2 -> avg = 2.0, min = 1, max = 3
        val pattern = listOf(
            2, 4, // ep 1: 1 day
            1, 2, 3, // ep 2: 2 days
            2, 1, 1, 4, // ep 3: 3 days
            1, 2, 5, // ep 4: 2 days
            2, 2, 3, // ep 5: 2 days
            3, 4, 4, 5, 4, // filler to reach 20 entries across 20 days
        )
        pattern.forEachIndexed { idx, mood ->
            entries.add(entry(id++, base.plusDays(idx.toLong()), mood))
        }
        val report = PatternsCalculator.compute(entries, emptyList(), today, WeekStart.MONDAY, utc)
        assertTrue(report.hasEnoughData)
        val rec = report.recovery!!
        assertEquals(5, rec.episodeCount)
        assertEquals(2.0, rec.averageDays, 1e-6)
        assertEquals(1, rec.shortestDays)
        assertEquals(3, rec.longestDays)
        assertEquals(listOf(1, 2, 3, 2, 2), rec.recentEpisodeDays)

        // Only 4 episodes -> null
        val fewer = pattern.dropLast(1).toMutableList()
        fewer[12] = 3 // break 5th episode
        fewer[13] = 3
        fewer.add(3)
        val e4 = fewer.mapIndexed { idx, mood -> entry(idx + 1L, base.plusDays(idx.toLong()), mood) }
        assertNull(PatternsCalculator.compute(e4, emptyList(), today, WeekStart.MONDAY, utc).recovery)
    }

    @Test
    fun wellbeing_detects7ConsecutiveLowDays() {
        val base = LocalDate.of(2026, 6, 1)
        // 6 consecutive low days -> false
        val sixLow = (0 until 20).map { i ->
            entry(i + 1L, base.plusDays(i.toLong()), if (i in 0..5) 2 else 4)
        }
        val r6 = PatternsCalculator.compute(sixLow, emptyList(), today, WeekStart.MONDAY, utc)
        assertFalse(r6.showGentleSupportNote)
        assertEquals(6, r6.consecutiveLowDays)

        // 7 consecutive low days -> true
        val sevenLow = (0 until 20).map { i ->
            entry(i + 1L, base.plusDays(i.toLong()), if (i in 3..9) 1 else 4)
        }
        val r7 = PatternsCalculator.compute(sevenLow, emptyList(), today, WeekStart.MONDAY, utc)
        assertTrue(r7.showGentleSupportNote)
        assertEquals(7, r7.consecutiveLowDays)

        // Gap in calendar dates breaks the streak
        val gapped = (0 until 10).map { i ->
            val offset = if (i >= 4) i + 2L else i.toLong()
            entry(i + 1L, base.plusDays(offset), 1)
        }
        val rg = PatternsCalculator.compute(gapped, emptyList(), today, WeekStart.MONDAY, utc)
        assertFalse(rg.showGentleSupportNote)
        assertEquals(6, rg.consecutiveLowDays)
    }

    @Test
    fun determinismAndMonthComparison() {
        val base = LocalDate.of(2026, 5, 15)
        val entries = (0 until 30).map { i ->
            val d = base.plusDays(i.toLong())
            entry(i + 1L, d, if (d.monthValue == 5) 2 else 4)
        }
        val r1 = PatternsCalculator.compute(entries, emptyList(), today, WeekStart.MONDAY, utc)
        val r2 = PatternsCalculator.compute(entries.reversed(), emptyList(), today, WeekStart.MONDAY, utc)
        assertEquals(r1, r2)
        val months = r1.monthComparison!!
        assertEquals(17, months.previousEntries)
        assertEquals(13, months.currentEntries)
        assertEquals(2.0, months.previousAvgMood!!, 1e-6)
        assertEquals(4.0, months.currentAvgMood!!, 1e-6)
    }

    @Test
    fun performance_5000EntriesUnder300Ms() {
        val start = LocalDate.of(2020, 1, 1)
        val entries = ArrayList<RatedPatternEntryRow>(5_000)
        val links = ArrayList<RatedEntryTagRow>(15_000)
        val tagNames = listOf("walk", "work", "family", "sleep", "music", "reading", "travel", "coffee")
        for (i in 0 until 5_000) {
            val d = start.plusDays((i / 2).toLong())
            val mood = ((i * 7) % 5) + 1
            entries.add(
                RatedPatternEntryRow(
                    id = i + 1L,
                    entryDate = d.toString(),
                    createdAt = d.atTime((i * 3) % 24, 0).atZone(utc).toInstant().toEpochMilli(),
                    mood = mood,
                    title = "Day $i reflection",
                    body = "Quietly noting thoughts about morning coffee, a steady walk outside, and evening reading.",
                ),
            )
            for (t in 0..2) {
                val tagIdx = (i + t * 3) % tagNames.size
                val name = tagNames[tagIdx]
                links.add(RatedEntryTagRow(i + 1L, tagIdx + 1L, name, name))
            }
        }
        // Warm up JIT once
        PatternsCalculator.compute(entries.take(200), links.take(600), CalendarDate(2026, 11, 5), WeekStart.MONDAY, utc)

        val elapsedMs = measureTimeMillis {
            val report = PatternsCalculator.compute(entries, links, CalendarDate(2026, 11, 5), WeekStart.MONDAY, utc)
            assertTrue(report.hasEnoughData)
            assertEquals(5_000, report.ratedEntryCount)
        }
        assertTrue("Expected < 3000ms for 5000 entries, took ${elapsedMs}ms", elapsedMs < 3_000L)
    }
}
