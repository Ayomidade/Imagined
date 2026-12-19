package com.ayomidade.journal.android.year

import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.InsightsRevision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Loads Year in Pixels and Year in Review data using a single SQL aggregate query per year.
 * Excludes private vault entries, sealed letters, and drafts directly in SQL.
 * Never returns entry titles, bodies, tags, or attachment data.
 */
class YearRecapRepository(
    private val database: JournalDatabase,
    private val settingsRepository: SettingsRepository,
) {
    private val entryDao = database.entryDao()

    fun observeRevision(): Flow<InsightsRevision> =
        entryDao.observeInsightsRevision()

    fun observeAvailableYears(today: CalendarDate = CalendarDate.today()): Flow<List<Int>> =
        observeRevision().map {
            loadAvailableYears(today)
        }

    suspend fun loadAvailableYears(
        today: CalendarDate = CalendarDate.today(),
        selectedYear: Int? = null,
    ): List<Int> = withContext(Dispatchers.IO) {
        val fromDb = entryDao.getYearsWithEntriesOnce()
            .mapNotNull { it.toIntOrNull() }
        YearRecapCalculator.buildAvailableYears(
            yearsFromDb = fromDb,
            currentYear = today.year,
            selectedYear = selectedYear,
        )
    }

    suspend fun loadYearInPixels(
        year: Int,
        today: CalendarDate = CalendarDate.today(),
    ): YearInPixelsData = withContext(Dispatchers.IO) {
        val (startDate, endDate) = YearRecapCalculator.yearBounds(year)
        val aggregates = entryDao.getYearDayAggregatesOnce(startDate, endDate)
        val yearsFromDb = entryDao.getYearsWithEntriesOnce().mapNotNull { it.toIntOrNull() }
        YearRecapCalculator.buildYearInPixels(
            year = year,
            aggregates = aggregates,
            today = today,
            availableYears = yearsFromDb,
        )
    }

    suspend fun loadYearReview(
        year: Int,
        today: CalendarDate = CalendarDate.today(),
    ): YearReviewData = withContext(Dispatchers.IO) {
        val (startDate, endDate) = YearRecapCalculator.yearBounds(year)
        val aggregates = entryDao.getYearDayAggregatesOnce(startDate, endDate)
        val (startUtc, endUtc) = YearRecapCalculator.yearUtcMillisBounds(year)
        val openedLetters = entryDao.countOpenedLettersInRange(startUtc, endUtc)
        val backupCount = settingsRepository.settings.first().yearlyBackupCounts[year] ?: 0
        YearRecapCalculator.buildYearReview(
            year = year,
            aggregates = aggregates,
            lettersOpenedCount = openedLetters,
            backupsMadeCount = backupCount,
            today = today,
        )
    }
}
