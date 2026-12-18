package com.ayomidade.journal.android.calendar

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.DayGroup
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.JournalYearMonth
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.TimelineInsightsPreview
import com.ayomidade.journal.android.model.WeekStart
import com.ayomidade.journal.android.prompts.WritingPrompts
import com.ayomidade.journal.android.ui.home.HomeUiState
import com.ayomidade.journal.android.ui.home.findTimelineIndexForDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class CalendarQueryTest {

    private lateinit var database: JournalDatabase
    private lateinit var repository: JournalRepository
    private var now = 1_750_000_000_000L

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = JournalDatabase.buildInMemory(context)
        repository = JournalRepository(
            database = database,
            clockMillis = { now.also { now += 1_000L } },
            ioDispatcher = Dispatchers.Unconfined,
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun monthBoundaries_excludeAdjacentMonthDays() = runBlocking {
        repository.createEntry("Jan end", "Body", Mood.GOOD, CalendarDate(2025, 1, 31), emptyList())
        repository.createEntry("Feb start", "Body", Mood.BRIGHT, CalendarDate(2025, 2, 1), emptyList())
        repository.createEntry("Feb end", "Body", Mood.LOW, CalendarDate(2025, 2, 28), emptyList())
        repository.createEntry("Mar start", "Body", Mood.STEADY, CalendarDate(2025, 3, 1), emptyList())

        val summaries = repository.getMonthSummaries(JournalYearMonth(2025, 2))
        assertEquals(setOf("2025-02-01", "2025-02-28"), summaries.keys)
    }

    @Test
    fun leapYear_includesFeb29OnlyInLeapYears() = runBlocking {
        assertEquals(29, JournalYearMonth(2024, 2).daysInMonth())
        assertEquals(CalendarDate(2024, 2, 29), JournalYearMonth(2024, 2).lastDay())
        assertEquals(28, JournalYearMonth(2025, 2).daysInMonth())
        assertEquals(CalendarDate(2025, 2, 28), JournalYearMonth(2025, 2).lastDay())

        repository.createEntry("Leap day", "Extra day", Mood.BRIGHT, CalendarDate(2024, 2, 29), emptyList())
        repository.createEntry("Next day", "March", Mood.STEADY, CalendarDate(2024, 3, 1), emptyList())

        val feb2024 = repository.getMonthSummaries(JournalYearMonth(2024, 2))
        assertEquals(setOf("2024-02-29"), feb2024.keys)
        assertEquals(1, feb2024.getValue("2024-02-29").entryCount)
        assertEquals(Mood.BRIGHT, feb2024.getValue("2024-02-29").roundedMood)
    }

    @Test
    fun multipleEntriesOnSameDay_computesCountAndRoundedAverageMood() = runBlocking {
        // 2 + 3 + 4 = 9 / 3 = 3.0 -> STEADY
        repository.createEntry("A1", "b", Mood.LOW, CalendarDate(2026, 12, 2), emptyList())
        repository.createEntry("A2", "b", Mood.STEADY, CalendarDate(2026, 12, 2), emptyList())
        repository.createEntry("A3", "b", Mood.GOOD, CalendarDate(2026, 12, 2), emptyList())

        // 4 + 5 + 5 = 14 / 3 = 4.666 -> BRIGHT
        repository.createEntry("B1", "b", Mood.GOOD, CalendarDate(2026, 12, 5), emptyList())
        repository.createEntry("B2", "b", Mood.BRIGHT, CalendarDate(2026, 12, 5), emptyList())
        repository.createEntry("B3", "b", Mood.BRIGHT, CalendarDate(2026, 12, 5), emptyList())

        // 1 + 2 + 4 = 7 / 3 = 2.333 -> LOW
        repository.createEntry("C1", "b", Mood.ROUGH, CalendarDate(2026, 12, 8), emptyList())
        repository.createEntry("C2", "b", Mood.LOW, CalendarDate(2026, 12, 8), emptyList())
        repository.createEntry("C3", "b", Mood.GOOD, CalendarDate(2026, 12, 8), emptyList())

        // 2 + 5 = 7 / 2 = 3.5 -> GOOD (4)
        repository.createEntry("D1", "b", Mood.LOW, CalendarDate(2026, 12, 12), emptyList())
        repository.createEntry("D2", "b", Mood.BRIGHT, CalendarDate(2026, 12, 12), emptyList())

        val summaries = repository.getMonthSummaries(JournalYearMonth(2026, 12))
        assertEquals(3, summaries.getValue("2026-12-02").entryCount)
        assertEquals(Mood.STEADY, summaries.getValue("2026-12-02").roundedMood)

        assertEquals(3, summaries.getValue("2026-12-05").entryCount)
        assertEquals(Mood.BRIGHT, summaries.getValue("2026-12-05").roundedMood)

        assertEquals(3, summaries.getValue("2026-12-08").entryCount)
        assertEquals(Mood.LOW, summaries.getValue("2026-12-08").roundedMood)

        assertEquals(2, summaries.getValue("2026-12-12").entryCount)
        assertEquals(Mood.GOOD, summaries.getValue("2026-12-12").roundedMood)
    }

    @Test
    fun noMoodEntries_returnNullAverageAndAreExcludedWhenMixedWithValidMood() = runBlocking {
        val db = database.openHelper.writableDatabase
        db.execSQL(
            """
            INSERT INTO entries (uuid, title, body, mood, entryDate, createdAt, updatedAt)
            VALUES (?, 'No mood day', 'Body', 0, '2026-12-10', 1000, 1000)
            """.trimIndent(),
            arrayOf(UUID.randomUUID().toString()),
        )
        db.execSQL(
            """
            INSERT INTO entries (uuid, title, body, mood, entryDate, createdAt, updatedAt)
            VALUES (?, 'Mixed no mood', 'Body', 0, '2026-12-11', 2000, 2000)
            """.trimIndent(),
            arrayOf(UUID.randomUUID().toString()),
        )
        repository.createEntry("Mixed bright", "Body", Mood.BRIGHT, CalendarDate(2026, 12, 11), emptyList())

        val summaries = repository.getMonthSummaries(JournalYearMonth(2026, 12))

        val onlyNoMood = summaries.getValue("2026-12-10")
        assertEquals(1, onlyNoMood.entryCount)
        assertNull(onlyNoMood.averageMood)
        assertNull(onlyNoMood.roundedMood)

        val mixed = summaries.getValue("2026-12-11")
        assertEquals(2, mixed.entryCount)
        assertEquals(5.0, mixed.averageMood!!, 0.0001)
        assertEquals(Mood.BRIGHT, mixed.roundedMood)
    }

    @Test
    fun monthSummaries_areInvariantAcrossTimeZones() = runBlocking {
        repository.createEntry("Edge day", "Stored as plain string", Mood.GOOD, CalendarDate(2026, 6, 1), emptyList())
        val originalTz = TimeZone.getDefault()
        try {
            val zones = listOf("Pacific/Kiritimati", "UTC", "America/Los_Angeles", "Pacific/Niue")
            for (zoneId in zones) {
                TimeZone.setDefault(TimeZone.getTimeZone(zoneId))
                val summaries = repository.getMonthSummaries(JournalYearMonth(2026, 6))
                assertEquals("Failed for zone $zoneId", setOf("2026-06-01"), summaries.keys)
            }
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    @Test
    fun buildMonthCells_respectsMondayAndSundayWeekStart() {
        // 2026-12-01 is Tuesday (ISO day 2).
        val dec2026 = JournalYearMonth(2026, 12)
        val mondayCells = dec2026.buildMonthCells(WeekStart.MONDAY)
        assertEquals(0, mondayCells.size % 7)
        assertEquals(1, mondayCells.indexOfFirst { it != null })
        assertEquals(CalendarDate(2026, 12, 1), mondayCells[1])
        assertEquals(CalendarDate(2026, 12, 31), mondayCells[31])

        val sundayCells = dec2026.buildMonthCells(WeekStart.SUNDAY)
        assertEquals(0, sundayCells.size % 7)
        assertEquals(2, sundayCells.indexOfFirst { it != null })
        assertEquals(CalendarDate(2026, 12, 1), sundayCells[2])
        assertEquals(CalendarDate(2026, 12, 31), sundayCells[32])
        assertTrue(mondayCells.filterNotNull().size == 31)
    }

    @Test
    fun findTimelineIndexForDate_handlesExactGapOlderAndBanners() {
        fun dummyEntry(id: Long, date: CalendarDate) = JournalEntry(
            id = id,
            uuid = "u-$id",
            title = "T$id",
            body = "B$id",
            mood = Mood.STEADY,
            entryDate = date,
            tags = emptyList(),
            createdAt = id * 100L,
            updatedAt = id * 100L,
        )

        val d17 = CalendarDate(2026, 12, 17)
        val d10 = CalendarDate(2026, 12, 10)
        val d02 = CalendarDate(2026, 12, 2)
        val groups = listOf(
            DayGroup(d17, listOf(dummyEntry(1, d17), dummyEntry(2, d17))),
            DayGroup(d10, listOf(dummyEntry(3, d10))),
            DayGroup(d02, listOf(dummyEntry(4, d02))),
        )
        val draft = Draft(
            key = 0L,
            entryId = null,
            title = "Draft",
            body = "",
            mood = Mood.STEADY,
            entryDate = d17,
            tags = emptyList(),
            updatedAt = 500L,
        )

        val plain = HomeUiState.Content(
            dayGroups = groups,
            pendingDraft = null,
            selectedEntry = null,
            selectedEntryAttachments = emptyList(),
            attachmentCounts = emptyMap(),
            showBackupReminder = false,
        )
        // 1 letters card is always shown on the timeline.
        assertEquals(1, findTimelineIndexForDate(plain, d17))
        assertEquals(4, findTimelineIndexForDate(plain, d10))
        assertEquals(4, findTimelineIndexForDate(plain, CalendarDate(2026, 12, 14)))
        assertEquals(6, findTimelineIndexForDate(plain, CalendarDate(2025, 1, 1)))

        val withBanners = plain.copy(showBackupReminder = true, pendingDraft = draft)
        assertEquals(3, findTimelineIndexForDate(withBanners, d17))
        assertEquals(6, findTimelineIndexForDate(withBanners, d10))
        assertEquals(8, findTimelineIndexForDate(withBanners, d02))

        // 1 backup + 1 draft + (1 pinned header + 2 pinned entries) + 1 onThisDay + 1 prompt + 1 insights + 1 letters = 9
        val withAllFeatures = withBanners.copy(
            pinnedEntries = listOf(dummyEntry(1, d17), dummyEntry(3, d10)),
            onThisDayEntries = listOf(dummyEntry(99, CalendarDate(2025, 12, 17))),
            promptOfTheDay = WritingPrompts.promptOfTheDay(d17),
            insightsPreview = TimelineInsightsPreview(allTimeCount = 4),
        )
        assertEquals(9, findTimelineIndexForDate(withAllFeatures, d17))
        assertEquals(12, findTimelineIndexForDate(withAllFeatures, d10))
        assertEquals(14, findTimelineIndexForDate(withAllFeatures, d02))

        val empty = plain.copy(dayGroups = emptyList())
        assertNull(findTimelineIndexForDate(empty, d17))
    }
}
