package com.ayomidade.journal.android.insights

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Mood
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class OnThisDayTest {

    private lateinit var database: JournalDatabase
    private lateinit var repository: JournalRepository

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = JournalDatabase.buildInMemory(context)
        repository = JournalRepository(
            database = database,
            clockMillis = { 1_750_000_000_000L },
            ioDispatcher = Dispatchers.Unconfined,
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun matchesMultiplePriorYearsAndExcludesCurrentYear() = runBlocking {
        repository.createEntry("2022 note", "", Mood.GOOD, CalendarDate(2022, 6, 15), emptyList())
        repository.createEntry("2024 note", "", Mood.BRIGHT, CalendarDate(2024, 6, 15), emptyList())
        repository.createEntry("2026 note", "", Mood.STEADY, CalendarDate(2026, 6, 15), emptyList())
        repository.createEntry("Other day", "", Mood.LOW, CalendarDate(2024, 6, 16), emptyList())

        val matches = repository.getOnThisDay(CalendarDate(2026, 6, 15))
        assertEquals(listOf("2024 note", "2022 note"), matches.map { it.title })
        assertEquals(2, OnThisDayMatcher.yearsAgo(CalendarDate(2024, 6, 15), CalendarDate(2026, 6, 15)))
        assertEquals(4, OnThisDayMatcher.yearsAgo(CalendarDate(2022, 6, 15), CalendarDate(2026, 6, 15)))
        assertTrue(repository.getOnThisDay(CalendarDate(2026, 1, 1)).isEmpty())
    }

    @Test
    fun leapDayPolicy_handlesLeapAndNonLeapYears() = runBlocking {
        repository.createEntry("Feb 28 2020", "", Mood.STEADY, CalendarDate(2020, 2, 28), emptyList())
        repository.createEntry("Feb 29 2020", "", Mood.BRIGHT, CalendarDate(2020, 2, 29), emptyList())
        repository.createEntry("Feb 28 2024", "", Mood.GOOD, CalendarDate(2024, 2, 28), emptyList())
        repository.createEntry("Feb 29 2024", "", Mood.GOOD, CalendarDate(2024, 2, 29), emptyList())

        // Non-leap Feb 28 (2026) surfaces earlier Feb 28 and Feb 29 entries.
        val nonLeapFeb28 = CalendarDate(2026, 2, 28)
        val nonLeapMatches = repository.getOnThisDay(nonLeapFeb28)
        assertEquals(
            listOf("Feb 29 2024", "Feb 28 2024", "Feb 29 2020", "Feb 28 2020"),
            nonLeapMatches.map { it.title },
        )
        assertTrue(OnThisDayMatcher.isLeapFallback(CalendarDate(2024, 2, 29), nonLeapFeb28))
        assertFalse(OnThisDayMatcher.isLeapFallback(CalendarDate(2024, 2, 28), nonLeapFeb28))

        // Leap year Feb 28 (2028) surfaces earlier Feb 28 only.
        val leapFeb28 = CalendarDate(2028, 2, 28)
        assertEquals(
            listOf("Feb 28 2024", "Feb 28 2020"),
            repository.getOnThisDay(leapFeb28).map { it.title },
        )

        // Leap year Feb 29 (2028) surfaces earlier Feb 29 only.
        val leapFeb29 = CalendarDate(2028, 2, 29)
        assertEquals(
            listOf("Feb 29 2024", "Feb 29 2020"),
            repository.getOnThisDay(leapFeb29).map { it.title },
        )
        assertFalse(OnThisDayMatcher.isLeapFallback(CalendarDate(2024, 2, 29), leapFeb29))
    }

    @Test
    fun usesPlainEntryDateIndependentOfTimeZone() = runBlocking {
        val originalTz = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
            repository.createEntry("Late night", "", Mood.STEADY, CalendarDate(2024, 12, 31), emptyList())

            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Niue"))
            val matches = repository.getOnThisDay(CalendarDate(2026, 12, 31))
            assertEquals(listOf("Late night"), matches.map { it.title })
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }
}
