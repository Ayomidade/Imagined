package com.ayomidade.journal.android.insights

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.InsightsDayAggregate
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.MoodCountRow
import com.ayomidade.journal.android.model.WeekStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class InsightsCalculatorTest {

    private lateinit var database: JournalDatabase
    private lateinit var repository: JournalRepository
    private lateinit var insightsRepository: InsightsRepository

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = JournalDatabase.buildInMemory(context)
        repository = JournalRepository(
            database = database,
            clockMillis = { 1_750_000_000_000L },
            ioDispatcher = Dispatchers.Unconfined,
        )
        insightsRepository = InsightsRepository(database, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun streaks_handleTodayMissingGapAndBoundaries() {
        val today = CalendarDate(2024, 3, 2)
        // Written Feb 28, Feb 29 (leap), Mar 1 -> today not written yet, current stays 3.
        val active = InsightsCalculator.computeStreaks(
            listOf(
                CalendarDate(2024, 2, 28),
                CalendarDate(2024, 2, 29),
                CalendarDate(2024, 3, 1),
            ),
            today,
        )
        assertEquals(3, active.current)
        assertEquals(3, active.longest)

        // Gap before yesterday resets current to 0 while keeping longest across year boundary.
        val lost = InsightsCalculator.computeStreaks(
            listOf(
                CalendarDate(2023, 12, 30),
                CalendarDate(2023, 12, 31),
                CalendarDate(2024, 1, 1),
                CalendarDate(2024, 1, 2),
                CalendarDate(2024, 2, 20),
            ),
            today,
        )
        assertEquals(0, lost.current)
        assertEquals(4, lost.longest)

        // Future dates are ignored and empty list yields zeros.
        assertEquals(0, InsightsCalculator.computeStreaks(emptyList(), today).longest)
        val withFuture = InsightsCalculator.computeStreaks(
            listOf(CalendarDate(2024, 3, 3), CalendarDate(2024, 3, 2)),
            today,
        )
        assertEquals(1, withFuture.current)
        assertEquals(1, withFuture.longest)
    }

    @Test
    fun wordCount_handlesEdgeCases() {
        assertEquals(0L, InsightsCalculator.countWords(""))
        assertEquals(0L, InsightsCalculator.countWords("   \n\t... "))
        assertEquals(3L, InsightsCalculator.countWords("don't give up"))
        assertEquals(2L, InsightsCalculator.countWords("well-being today"))
        assertEquals(4L, InsightsCalculator.countWords("One, two!\nThree\tfour."))
    }

    @Test
    fun computeInsights_handlesWeighted12MonthTrendNullGapsAndWeekStart() {
        // 2026-12-17 is a Thursday (ISO 4).
        val today = CalendarDate(2026, 12, 17)
        val aggregates = listOf(
            // Two days in Dec 2026 with different entry counts: (10 + 1) / (2 + 1) = 11/3, NOT (5 + 1)/2 = 3.
            InsightsDayAggregate("2026-12-13", entryCount = 2, moodSum = 10, moodCount = 2), // Sunday
            InsightsDayAggregate("2026-12-16", entryCount = 1, moodSum = 1, moodCount = 1),  // Wednesday
            InsightsDayAggregate("2026-12-17", entryCount = 1, moodSum = 0, moodCount = 0),  // No mood
            InsightsDayAggregate("2026-01-05", entryCount = 3, moodSum = 12, moodCount = 3), // Monday
        )
        val moodCounts = listOf(MoodCountRow(5, 2), MoodCountRow(4, 3), MoodCountRow(1, 1))

        val mondayStart = InsightsCalculator.computeInsights(
            dayAggregates = aggregates,
            moodCounts = moodCounts,
            topTags = emptyList(),
            totalWords = 120L,
            today = today,
            weekStart = WeekStart.MONDAY,
            locale = Locale.US,
        )
        assertEquals(2, mondayStart.thisWeekCount) // Wed + Thu (Sun excluded)
        assertEquals(4, mondayStart.thisMonthCount)
        assertEquals(7, mondayStart.allTimeCount)
        assertEquals(120L, mondayStart.totalWords)
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), mondayStart.weekdayCounts.map { it.dayOfWeekIso })
        assertEquals(3, mondayStart.weekdayCounts[0].count) // Monday
        assertEquals(2, mondayStart.weekdayCounts[6].count) // Sunday

        val sundayStart = InsightsCalculator.computeInsights(
            dayAggregates = aggregates,
            moodCounts = moodCounts,
            topTags = emptyList(),
            totalWords = 120L,
            today = today,
            weekStart = WeekStart.SUNDAY,
            locale = Locale.US,
        )
        assertEquals(4, sundayStart.thisWeekCount) // Sun (2) + Wed (1) + Thu (1)
        assertEquals(listOf(7, 1, 2, 3, 4, 5, 6), sundayStart.weekdayCounts.map { it.dayOfWeekIso })

        // 7-day trend contains null gaps on days without mood.
        assertEquals(7, mondayStart.moodTrend7Days.size)
        assertNull(mondayStart.moodTrend7Days.last().averageMood)
        assertEquals(1.0, mondayStart.moodTrend7Days[5].averageMood!!, 0.0001)
        assertNull(mondayStart.moodTrend7Days[4].averageMood)

        // 12-month trend is entry-weighted and leaves empty months null.
        assertEquals(12, mondayStart.moodTrend12Months.size)
        assertEquals(11.0 / 3.0, mondayStart.moodTrend12Months[11].averageMood!!, 0.0001) // Dec 2026
        assertNull(mondayStart.moodTrend12Months[10].averageMood) // Nov 2026
        assertEquals(4.0, mondayStart.moodTrend12Months[0].averageMood!!, 0.0001) // Jan 2026

        assertEquals(2, mondayStart.moodCounts[Mood.BRIGHT])
        assertEquals(0, mondayStart.moodCounts[Mood.STEADY])
    }

    @Test
    fun insightsRepository_emptyAndBatchedWordCount() = runBlocking {
        val today = CalendarDate(2026, 12, 17)
        val empty = insightsRepository.loadInsights(today, WeekStart.MONDAY, locale = Locale.US)
        assertEquals(0, empty.allTimeCount)
        assertEquals(0L, empty.totalWords)

        // Insert 205 entries (exceeds 200 batch size) with 3 words each (1 title + 2 body).
        repeat(205) { i ->
            repository.createEntry(
                title = "Note$i",
                body = "two words",
                mood = Mood.GOOD,
                entryDate = today,
                tags = if (i < 5) listOf("Calm") else emptyList(),
            )
        }
        val data = insightsRepository.loadInsights(today, WeekStart.MONDAY, locale = Locale.US)
        assertEquals(205, data.allTimeCount)
        assertEquals(615L, data.totalWords)
        assertEquals("Calm", data.topTags.first().name)
        assertEquals(5, data.topTags.first().entryCount)
    }
}
