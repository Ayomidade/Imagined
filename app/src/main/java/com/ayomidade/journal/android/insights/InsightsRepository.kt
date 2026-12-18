package com.ayomidade.journal.android.insights

import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.InsightsData
import com.ayomidade.journal.android.model.InsightsRevision
import com.ayomidade.journal.android.model.TimelineInsightsPreview
import com.ayomidade.journal.android.model.WeekStart
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.util.Locale

class InsightsRepository(
    database: JournalDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val entryDao = database.entryDao()

    fun observeRevision(): Flow<InsightsRevision> =
        entryDao.observeInsightsRevision().distinctUntilChanged()

    suspend fun loadTimelinePreview(
        today: CalendarDate,
        weekStart: WeekStart,
    ): TimelineInsightsPreview = withContext(ioDispatcher) {
        val aggregates = entryDao.getInsightsDayAggregatesOnce()
        InsightsCalculator.computeTimelinePreview(aggregates, today, weekStart)
    }

    suspend fun loadInsights(
        today: CalendarDate,
        weekStart: WeekStart,
        topTagLimit: Int = DEFAULT_TOP_TAG_LIMIT,
        locale: Locale = Locale.getDefault(),
    ): InsightsData = withContext(ioDispatcher) {
        val aggregates = entryDao.getInsightsDayAggregatesOnce()
        if (aggregates.isEmpty()) {
            return@withContext InsightsCalculator.computeInsights(
                dayAggregates = emptyList(),
                moodCounts = emptyList(),
                topTags = emptyList(),
                totalWords = 0L,
                today = today,
                weekStart = weekStart,
                locale = locale,
            )
        }
        val moodCounts = entryDao.getMoodCountsOnce()
        val topTags = entryDao.getTopTagsOnce(topTagLimit)
        val totalWords = computeTotalWordsInternal()
        InsightsCalculator.computeInsights(
            dayAggregates = aggregates,
            moodCounts = moodCounts,
            topTags = topTags,
            totalWords = totalWords,
            today = today,
            weekStart = weekStart,
            locale = locale,
        )
    }

    private suspend fun computeTotalWordsInternal(): Long {
        var total = 0L
        var lastId = 0L
        while (true) {
            val batch = entryDao.getEntryTextBatchAfterId(lastId, WORD_COUNT_BATCH_SIZE)
            if (batch.isEmpty()) break
            for (slice in batch) {
                total += InsightsCalculator.countWords(slice.title)
                total += InsightsCalculator.countWords(slice.body)
                lastId = slice.id
            }
            if (batch.size < WORD_COUNT_BATCH_SIZE) break
        }
        return total
    }

    companion object {
        private const val DEFAULT_TOP_TAG_LIMIT = 8
        private const val WORD_COUNT_BATCH_SIZE = 200
    }
}
