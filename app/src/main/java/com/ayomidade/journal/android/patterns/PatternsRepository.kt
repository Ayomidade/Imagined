package com.ayomidade.journal.android.patterns

import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.i18n.AppLanguage
import com.ayomidade.journal.android.i18n.LanguageManager
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.WeekStart
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.time.ZoneId

private data class PatternsCacheKey(
    val revision: PatternsRevision,
    val today: CalendarDate,
    val weekStart: WeekStart,
    val zoneId: String,
)

private data class WeeklyCacheKey(
    val revision: PatternsRevision,
    val today: CalendarDate,
    val weekStart: WeekStart,
    val language: AppLanguage,
)

class PatternsRepository(
    database: JournalDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val entryDao = database.entryDao()
    private val lock = Any()
    private var cachedPatternsKey: PatternsCacheKey? = null
    private var cachedPatternsReport: PatternsReport? = null
    private var cachedWeeklyKey: WeeklyCacheKey? = null
    private var cachedWeeklyHistory: WeeklyReviewHistory? = null

    fun observeRevision(): Flow<PatternsRevision> =
        entryDao.observePatternsRevision().distinctUntilChanged()

    suspend fun loadPatterns(
        revision: PatternsRevision,
        today: CalendarDate,
        weekStart: WeekStart,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): PatternsReport {
        val key = PatternsCacheKey(revision, today, weekStart, zoneId.id)
        synchronized(lock) {
            if (cachedPatternsKey == key) {
                cachedPatternsReport?.let { return it }
            }
        }
        val (entries, tagLinks) = withContext(ioDispatcher) {
            entryDao.getRatedPatternEntryRowsOnce() to entryDao.getRatedEntryTagLinksOnce()
        }
        val report = withContext(computeDispatcher) {
            PatternsCalculator.compute(
                entries = entries,
                tagLinks = tagLinks,
                today = today,
                weekStart = weekStart,
                zoneId = zoneId,
            )
        }
        synchronized(lock) {
            cachedPatternsKey = key
            cachedPatternsReport = report
        }
        return report
    }

    suspend fun loadWeeklyReviewHistory(
        revision: PatternsRevision,
        today: CalendarDate,
        weekStart: WeekStart,
        language: AppLanguage = AppLanguage.EN,
    ): WeeklyReviewHistory {
        val effectiveLanguage = LanguageManager.resolveEffectiveLanguage(language)
        val key = WeeklyCacheKey(revision, today, weekStart, effectiveLanguage)
        synchronized(lock) {
            if (cachedWeeklyKey == key) {
                cachedWeeklyHistory?.let { return it }
            }
        }
        val (rangeStart, rangeEnd) = WeeklyReviewCalculator.requiredDateRange(today, weekStart)
        val startIso = rangeStart.toIsoString()
        val endIso = rangeEnd.toIsoString()
        val (entries, tagLinks) = withContext(ioDispatcher) {
            entryDao.getWeeklyReviewEntryRowsOnce(startIso, endIso) to
                entryDao.getWeeklyReviewTagLinksOnce(startIso, endIso)
        }
        val history = withContext(computeDispatcher) {
            WeeklyReviewCalculator.computeHistory(
                entries = entries,
                tagLinks = tagLinks,
                today = today,
                weekStart = weekStart,
                language = effectiveLanguage,
            )
        }
        synchronized(lock) {
            cachedWeeklyKey = key
            cachedWeeklyHistory = history
        }
        return history
    }

    fun clearCache() = synchronized(lock) {
        cachedPatternsKey = null
        cachedPatternsReport = null
        cachedWeeklyKey = null
        cachedWeeklyHistory = null
    }
}
