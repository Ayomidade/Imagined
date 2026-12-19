package com.ayomidade.journal.android.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface EntryDao {

    @Transaction
    @Query(
        """
        SELECT * FROM entries
        WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL)
        ORDER BY entryDate DESC, createdAt DESC, id DESC
        """,
    )
    fun observeAllWithTags(): Flow<List<EntryWithTags>>

    @Query("SELECT COUNT(*) FROM entries WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL)")
    fun observeEntryCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM entries WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL)")
    suspend fun countEntries(): Int

    /** Unfiltered total entry count for encrypted backup size estimates and restore results. */
    @Query("SELECT COUNT(*) FROM entries")
    suspend fun countAllEntries(): Int

    @Transaction
    @Query("SELECT * FROM entries WHERE id = :entryId LIMIT 1")
    fun observeByIdWithTags(entryId: Long): Flow<EntryWithTags?>

    @Transaction
    @Query("SELECT * FROM entries WHERE id = :entryId LIMIT 1")
    suspend fun getByIdWithTags(entryId: Long): EntryWithTags?

    @Transaction
    @Query("SELECT * FROM entries ORDER BY id ASC")
    suspend fun getAllWithTagsOnce(): List<EntryWithTags>

    @Query("SELECT * FROM entries ORDER BY entryDate ASC, createdAt ASC, id ASC")
    suspend fun getAllEntriesOnce(): List<EntryEntity>

    @Query("SELECT * FROM entries WHERE uuid = :uuid LIMIT 1")
    suspend fun findEntryByUuid(uuid: String): EntryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEntry(entry: EntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEntries(entries: List<EntryEntity>): List<Long>

    /** Uses @Update rather than REPLACE so ON DELETE CASCADE never drops child rows. */
    @Update
    suspend fun updateEntry(entry: EntryEntity)

    @Query("DELETE FROM entries WHERE id = :entryId")
    suspend fun deleteEntryById(entryId: Long)

    @Query("DELETE FROM entries")
    suspend fun deleteAllEntries()

    // Tags (hide tags attached exclusively to hidden entries or unopened letters; preserve zero-entry tags)
    @Query(
        """
        SELECT t.* FROM tags t
        WHERE NOT EXISTS (
            SELECT 1 FROM entry_tags et2
            INNER JOIN entries e2 ON e2.id = et2.entryId
            WHERE et2.tagId = t.id AND (e2.hidden = 1 OR (e2.kind = 'LETTER' AND e2.openedAt IS NULL))
        ) OR EXISTS (
            SELECT 1 FROM entry_tags et3
            INNER JOIN entries e3 ON e3.id = et3.entryId
            WHERE et3.tagId = t.id AND e3.hidden = 0 AND (e3.kind != 'LETTER' OR e3.openedAt IS NOT NULL)
        )
        ORDER BY t.normalizedName ASC
        """,
    )
    fun observeAllTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags ORDER BY normalizedName ASC, id ASC")
    suspend fun getAllTagsOnce(): List<TagEntity>

    @Query("SELECT * FROM tags WHERE uuid = :uuid LIMIT 1")
    suspend fun findTagByUuid(uuid: String): TagEntity?

    @Query("SELECT * FROM tags WHERE normalizedName = :normalizedName LIMIT 1")
    suspend fun findTagByNormalizedName(normalizedName: String): TagEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTag(tag: TagEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTags(tags: List<TagEntity>): List<Long>

    @Query("DELETE FROM tags")
    suspend fun deleteAllTags()

    @Query("SELECT * FROM entry_tags ORDER BY entryId ASC, tagId ASC")
    suspend fun getAllCrossRefsOnce(): List<EntryTagCrossRef>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCrossRefs(crossRefs: List<EntryTagCrossRef>)

    @Query("DELETE FROM entry_tags WHERE entryId = :entryId")
    suspend fun clearTagsForEntry(entryId: Long)

    @Query("DELETE FROM entry_tags")
    suspend fun deleteAllCrossRefs()

    // FTS sync and lookup
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFts(fts: EntryFtsEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFtsAll(rows: List<EntryFtsEntity>)

    @Query("DELETE FROM entries_fts WHERE rowid = :entryId")
    suspend fun deleteFtsByEntryId(entryId: Long)

    @Query("DELETE FROM entries_fts")
    suspend fun clearAllFts()

    @Query("SELECT COUNT(*) FROM entries_fts")
    suspend fun countFtsRows(): Int

    @Transaction
    @Query(
        """
        SELECT entries.* FROM entries
        INNER JOIN entries_fts ON entries.id = entries_fts.rowid
        WHERE entries.hidden = 0
          AND (entries.kind != 'LETTER' OR entries.openedAt IS NOT NULL)
          AND entries_fts MATCH :ftsQuery
        ORDER BY entries.entryDate DESC, entries.createdAt DESC, entries.id DESC
        """,
    )
    suspend fun searchWithTags(ftsQuery: String): List<EntryWithTags>

    // Calendar (covering index over entryDate and mood; never reads entry bodies)
    @Query(
        """
        SELECT entryDate,
               COUNT(*) AS entryCount,
               AVG(CASE WHEN mood BETWEEN 1 AND 5 THEN mood END) AS averageMood
        FROM entries
        WHERE hidden = 0
          AND (kind != 'LETTER' OR openedAt IS NOT NULL)
          AND entryDate >= :startDate AND entryDate <= :endDate
        GROUP BY entryDate
        ORDER BY entryDate ASC
        """,
    )
    fun observeMonthSummaries(
        startDate: String,
        endDate: String,
    ): Flow<List<com.ayomidade.journal.android.model.CalendarDaySummary>>

    @Query(
        """
        SELECT entryDate,
               COUNT(*) AS entryCount,
               AVG(CASE WHEN mood BETWEEN 1 AND 5 THEN mood END) AS averageMood
        FROM entries
        WHERE hidden = 0
          AND (kind != 'LETTER' OR openedAt IS NOT NULL)
          AND entryDate >= :startDate AND entryDate <= :endDate
        GROUP BY entryDate
        ORDER BY entryDate ASC
        """,
    )
    suspend fun getMonthSummariesOnce(
        startDate: String,
        endDate: String,
    ): List<com.ayomidade.journal.android.model.CalendarDaySummary>

    @Transaction
    @Query(
        """
        SELECT * FROM entries
        WHERE hidden = 0
          AND (kind != 'LETTER' OR openedAt IS NOT NULL)
          AND entryDate = :entryDate
        ORDER BY createdAt DESC, id DESC
        """,
    )
    fun observeEntriesForDate(entryDate: String): Flow<List<EntryWithTags>>

    @Transaction
    @Query("SELECT * FROM entries WHERE id IN (:entryIds)")
    suspend fun getEntriesWithTagsByIds(entryIds: List<Long>): List<EntryWithTags>

    // Tag management (exclude hidden entries and unopened letters from counts; hide exclusive tags)
    @Query(
        """
        SELECT t.id, t.uuid, t.name, t.normalizedName,
               COUNT(e.id) AS entryCount
        FROM tags t
        LEFT JOIN entry_tags et ON t.id = et.tagId
        LEFT JOIN entries e ON e.id = et.entryId AND e.hidden = 0 AND (e.kind != 'LETTER' OR e.openedAt IS NOT NULL)
        WHERE NOT EXISTS (
            SELECT 1 FROM entry_tags et2
            INNER JOIN entries e2 ON e2.id = et2.entryId
            WHERE et2.tagId = t.id AND (e2.hidden = 1 OR (e2.kind = 'LETTER' AND e2.openedAt IS NULL))
        ) OR EXISTS (
            SELECT 1 FROM entry_tags et3
            INNER JOIN entries e3 ON e3.id = et3.entryId
            WHERE et3.tagId = t.id AND e3.hidden = 0 AND (e3.kind != 'LETTER' OR e3.openedAt IS NOT NULL)
        )
        GROUP BY t.id
        ORDER BY t.normalizedName ASC
        """,
    )
    fun observeTagsWithCounts(): Flow<List<com.ayomidade.journal.android.model.TagWithCount>>

    /** Tag list with counts across visible and hidden entries, excluding unopened letters (for unlocked vault export). */
    @Query(
        """
        SELECT t.id, t.uuid, t.name, t.normalizedName, COUNT(e.id) AS entryCount
        FROM tags t
        LEFT JOIN entry_tags et ON t.id = et.tagId
        LEFT JOIN entries e ON e.id = et.entryId AND (e.kind != 'LETTER' OR e.openedAt IS NOT NULL)
        WHERE NOT EXISTS (
            SELECT 1 FROM entry_tags et2
            INNER JOIN entries e2 ON e2.id = et2.entryId
            WHERE et2.tagId = t.id AND e2.kind = 'LETTER' AND e2.openedAt IS NULL
        ) OR EXISTS (
            SELECT 1 FROM entry_tags et3
            INNER JOIN entries e3 ON e3.id = et3.entryId
            WHERE et3.tagId = t.id AND (e3.kind != 'LETTER' OR e3.openedAt IS NOT NULL)
        )
        GROUP BY t.id
        ORDER BY t.normalizedName ASC
        """,
    )
    fun observeAllTagsWithCounts(): Flow<List<com.ayomidade.journal.android.model.TagWithCount>>

    @Query(
        """
        SELECT t.id, t.uuid, t.name, t.normalizedName, COUNT(e.id) AS entryCount
        FROM tags t
        LEFT JOIN entry_tags et ON t.id = et.tagId
        LEFT JOIN entries e ON e.id = et.entryId AND e.hidden = 0 AND (e.kind != 'LETTER' OR e.openedAt IS NOT NULL)
        WHERE t.id = :tagId
        GROUP BY t.id
        LIMIT 1
        """,
    )
    suspend fun getTagWithCountById(tagId: Long): com.ayomidade.journal.android.model.TagWithCount?

    @Query("SELECT * FROM tags WHERE id = :tagId LIMIT 1")
    suspend fun getTagById(tagId: Long): TagEntity?

    @Query("UPDATE tags SET name = :name, normalizedName = :normalizedName WHERE id = :tagId")
    suspend fun updateTagName(tagId: Long, name: String, normalizedName: String)

    @Query("DELETE FROM tags WHERE id = :tagId")
    suspend fun deleteTagById(tagId: Long)

    @Query("SELECT entryId FROM entry_tags WHERE tagId = :tagId")
    suspend fun getEntryIdsForTag(tagId: Long): List<Long>

    @Query("DELETE FROM entry_tags WHERE tagId = :tagId")
    suspend fun deleteCrossRefsForTag(tagId: Long)

    @Query("UPDATE entries SET updatedAt = :updatedAt WHERE id IN (:entryIds)")
    suspend fun updateEntriesUpdatedAt(entryIds: List<Long>, updatedAt: Long)

    @Query(
        """
        SELECT MAX(e.updatedAt)
        FROM entries e
        INNER JOIN entry_tags et ON et.entryId = e.id
        WHERE et.tagId = :tagId
        """,
    )
    suspend fun getMaxEntryUpdatedAtForTag(tagId: Long): Long?

    // Parameterized raw queries for filtered keyset-paginated search
    @androidx.room.RawQuery
    suspend fun rawSearchEntries(query: androidx.sqlite.db.SupportSQLiteQuery): List<EntryEntity>

    @androidx.room.RawQuery
    suspend fun rawCountEntries(query: androidx.sqlite.db.SupportSQLiteQuery): Int

    // Pinned entries
    @Transaction
    @Query(
        """
        SELECT * FROM entries
        WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL) AND pinnedAt IS NOT NULL
        ORDER BY pinnedAt DESC, id DESC
        """,
    )
    fun observePinnedWithTags(): Flow<List<EntryWithTags>>

    @Query("SELECT COUNT(*) FROM entries WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL) AND pinnedAt IS NOT NULL")
    suspend fun countPinned(): Int

    @Query("UPDATE entries SET pinnedAt = :pinnedAt, updatedAt = :updatedAt WHERE id = :entryId")
    suspend fun updatePinnedAt(entryId: Long, pinnedAt: Long?, updatedAt: Long)

    // Private vault queries (only consumed by the unlocked Vault screen or vault wipe)
    @Transaction
    @Query("SELECT * FROM entries WHERE hidden = 1 ORDER BY entryDate DESC, createdAt DESC, id DESC")
    fun observeHiddenWithTags(): Flow<List<EntryWithTags>>

    @Query("SELECT COUNT(*) FROM entries WHERE hidden = 1")
    fun observeHiddenEntryCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM entries WHERE hidden = 1")
    suspend fun countHiddenEntries(): Int

    @Query("SELECT id FROM entries WHERE hidden = 1")
    suspend fun getHiddenEntryIdsOnce(): List<Long>

    @Query("UPDATE entries SET hidden = :hidden, pinnedAt = :pinnedAt, updatedAt = :updatedAt WHERE id = :entryId")
    suspend fun updateHidden(entryId: Long, hidden: Boolean, pinnedAt: Long?, updatedAt: Long)

    @Query("DELETE FROM entries WHERE id IN (:entryIds)")
    suspend fun deleteEntriesByIds(entryIds: List<Long>)

    @Query("DELETE FROM entries_fts WHERE rowid IN (:entryIds)")
    suspend fun deleteFtsByEntryIds(entryIds: List<Long>)

    // On this day and reminder metadata
    @Query("SELECT MIN(entryDate) FROM entries WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL)")
    fun observeEarliestEntryDate(): Flow<String?>

    @Query("SELECT MIN(entryDate) FROM entries WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL)")
    suspend fun getEarliestEntryDateOnce(): String?

    @Transaction
    @Query(
        """
        SELECT * FROM entries
        WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL) AND entryDate IN (:dates)
        ORDER BY entryDate DESC, createdAt DESC, id DESC
        """,
    )
    fun observeEntriesForDates(dates: List<String>): Flow<List<EntryWithTags>>

    @Transaction
    @Query(
        """
        SELECT * FROM entries
        WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL) AND entryDate IN (:dates)
        ORDER BY entryDate DESC, createdAt DESC, id DESC
        """,
    )
    suspend fun getEntriesForDatesOnce(dates: List<String>): List<EntryWithTags>

    @Query("SELECT COUNT(*) FROM entries WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL) AND entryDate = :entryDate")
    suspend fun countEntriesForDate(entryDate: String): Int

    // Insights aggregates (covered by entryDate/mood and entry_tags indexes)
    @Query("SELECT COUNT(*) AS entryCount, MAX(updatedAt) AS maxUpdatedAt FROM entries WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL)")
    fun observeInsightsRevision(): Flow<com.ayomidade.journal.android.model.InsightsRevision>

    @Query(
        """
        SELECT entryDate,
               COUNT(*) AS entryCount,
               SUM(CASE WHEN mood BETWEEN 1 AND 5 THEN mood ELSE 0 END) AS moodSum,
               SUM(CASE WHEN mood BETWEEN 1 AND 5 THEN 1 ELSE 0 END) AS moodCount
        FROM entries
        WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL)
        GROUP BY entryDate
        ORDER BY entryDate ASC
        """,
    )
    suspend fun getInsightsDayAggregatesOnce(): List<com.ayomidade.journal.android.model.InsightsDayAggregate>

    @Query(
        """
        SELECT mood, COUNT(*) AS count
        FROM entries
        WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL) AND mood BETWEEN 1 AND 5
        GROUP BY mood
        ORDER BY mood ASC
        """,
    )
    suspend fun getMoodCountsOnce(): List<com.ayomidade.journal.android.model.MoodCountRow>

    @Query(
        """
        SELECT t.id, t.uuid, t.name, t.normalizedName, COUNT(e.id) AS entryCount
        FROM tags t
        INNER JOIN entry_tags et ON t.id = et.tagId
        INNER JOIN entries e ON e.id = et.entryId AND e.hidden = 0 AND (e.kind != 'LETTER' OR e.openedAt IS NOT NULL)
        GROUP BY t.id
        ORDER BY entryCount DESC, t.normalizedName ASC
        LIMIT :limit
        """,
    )
    suspend fun getTopTagsOnce(limit: Int): List<com.ayomidade.journal.android.model.TagWithCount>

    @Query(
        """
        SELECT id, title, body FROM entries
        WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL) AND id > :afterId
        ORDER BY id ASC LIMIT :limit
        """,
    )
    suspend fun getEntryTextBatchAfterId(
        afterId: Long,
        limit: Int,
    ): List<com.ayomidade.journal.android.model.EntryTextSlice>

    // Patterns and Weekly Review (exclude hidden vault entries, unopened letters, and drafts)
    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM entries WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL)) AS entryCount,
            (SELECT MAX(updatedAt) FROM entries WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL)) AS maxUpdatedAt,
            (SELECT COALESCE(SUM(CASE WHEN mood BETWEEN 1 AND 5 THEN mood ELSE 0 END), 0) FROM entries WHERE hidden = 0 AND (kind != 'LETTER' OR openedAt IS NOT NULL)) AS moodSum,
            (SELECT COUNT(*) FROM entry_tags et INNER JOIN entries e ON e.id = et.entryId WHERE e.hidden = 0 AND (e.kind != 'LETTER' OR e.openedAt IS NOT NULL)) AS tagLinkCount,
            (SELECT COUNT(*) FROM tags) AS tagCount
        """,
    )
    fun observePatternsRevision(): Flow<com.ayomidade.journal.android.patterns.PatternsRevision>

    @Query(
        """
        SELECT id, entryDate, createdAt, mood, title, body
        FROM entries
        WHERE hidden = 0
          AND (kind != 'LETTER' OR openedAt IS NOT NULL)
          AND mood BETWEEN 1 AND 5
        ORDER BY entryDate ASC, createdAt ASC, id ASC
        """,
    )
    suspend fun getRatedPatternEntryRowsOnce(): List<com.ayomidade.journal.android.patterns.RatedPatternEntryRow>

    @Query(
        """
        SELECT et.entryId, t.id AS tagId, t.name, t.normalizedName
        FROM entry_tags et
        INNER JOIN tags t ON t.id = et.tagId
        INNER JOIN entries e ON e.id = et.entryId
        WHERE e.hidden = 0
          AND (e.kind != 'LETTER' OR e.openedAt IS NOT NULL)
          AND e.mood BETWEEN 1 AND 5
        ORDER BY et.entryId ASC, t.normalizedName ASC
        """,
    )
    suspend fun getRatedEntryTagLinksOnce(): List<com.ayomidade.journal.android.patterns.RatedEntryTagRow>

    @Query(
        """
        SELECT id, entryDate, mood
        FROM entries
        WHERE hidden = 0
          AND (kind != 'LETTER' OR openedAt IS NOT NULL)
          AND entryDate >= :startDate
          AND entryDate <= :endDate
        ORDER BY entryDate ASC, id ASC
        """,
    )
    suspend fun getWeeklyReviewEntryRowsOnce(
        startDate: String,
        endDate: String,
    ): List<com.ayomidade.journal.android.patterns.WeeklyReviewEntryRow>

    @Query(
        """
        SELECT et.entryId, t.name, t.normalizedName
        FROM entry_tags et
        INNER JOIN tags t ON t.id = et.tagId
        INNER JOIN entries e ON e.id = et.entryId
        WHERE e.hidden = 0
          AND (e.kind != 'LETTER' OR e.openedAt IS NOT NULL)
          AND e.entryDate >= :startDate
          AND e.entryDate <= :endDate
        ORDER BY et.entryId ASC, t.normalizedName ASC
        """,
    )
    suspend fun getWeeklyReviewTagLinksOnce(
        startDate: String,
        endDate: String,
    ): List<com.ayomidade.journal.android.patterns.WeeklyReviewTagRow>

    // Letters to future you (strictly excludes title, body, mood, tags, and attachment counts from list projection)
    @Query(
        """
        SELECT id, uuid, entryDate, sealedUntil, sealedAt, openedAt, openedEarly, label, updatedAt
        FROM entries
        WHERE kind = 'LETTER'
        ORDER BY
            CASE WHEN openedAt IS NULL THEN 0 ELSE 1 END ASC,
            CASE WHEN openedAt IS NULL THEN sealedUntil ELSE entryDate END ASC,
            openedAt DESC,
            id DESC
        """,
    )
    fun observeLetterSummaries(): Flow<List<LetterSummaryRow>>

    @Query("SELECT COUNT(*) FROM entries WHERE kind = 'LETTER'")
    fun observeLetterCount(): Flow<Int>

    @Query(
        """
        SELECT DISTINCT sealedUntil FROM entries
        WHERE kind = 'LETTER' AND openedAt IS NULL AND sealedUntil IS NOT NULL
        ORDER BY sealedUntil ASC
        """,
    )
    suspend fun getPendingLetterOpenDatesOnce(): List<String>

    @Query("SELECT COUNT(*) FROM entries WHERE kind = 'LETTER' AND openedAt IS NULL")
    suspend fun countUnopenedLetters(): Int

    @Query(
        """
        SELECT COUNT(*) FROM entries
        WHERE kind = 'LETTER' AND openedAt IS NULL
          AND (:startDate IS NULL OR entryDate >= :startDate)
          AND (:endDate IS NULL OR entryDate <= :endDate)
        """,
    )
    suspend fun countUnopenedLettersInDateRange(startDate: String?, endDate: String?): Int

    @Query(
        """
        SELECT COUNT(DISTINCT e.id) FROM entries e
        INNER JOIN entry_tags et ON et.entryId = e.id
        INNER JOIN tags t ON t.id = et.tagId
        WHERE e.kind = 'LETTER' AND e.openedAt IS NULL AND t.normalizedName = :normalizedName
        """,
    )
    suspend fun countUnopenedLettersForTag(normalizedName: String): Int

    @Query(
        """
        UPDATE entries
        SET sealedUntil = :sealedUntil, updatedAt = :updatedAt
        WHERE id = :entryId AND kind = 'LETTER' AND openedAt IS NULL
        """,
    )
    suspend fun updateLetterSealedUntil(entryId: Long, sealedUntil: String, updatedAt: Long): Int

    @Query(
        """
        UPDATE entries
        SET openedAt = :openedAt, openedEarly = :openedEarly, moodNow = :moodNow, updatedAt = :updatedAt
        WHERE id = :entryId AND kind = 'LETTER' AND openedAt IS NULL
        """,
    )
    suspend fun markLetterOpened(
        entryId: Long,
        openedAt: Long,
        openedEarly: Boolean,
        moodNow: Int?,
        updatedAt: Long,
    ): Int

    // Year in pixels & Year in review aggregates (excludes vault entries, sealed letters, and drafts table)
    @Query(
        """
        SELECT
            entryDate AS entryDate,
            COUNT(*) AS entryCount,
            COALESCE(SUM(CASE WHEN mood BETWEEN 1 AND 5 THEN mood ELSE 0 END), 0) AS moodSum,
            SUM(CASE WHEN mood BETWEEN 1 AND 5 THEN 1 ELSE 0 END) AS moodCount
        FROM entries
        WHERE hidden = 0
          AND (kind != 'LETTER' OR openedAt IS NOT NULL)
          AND entryDate >= :startDate
          AND entryDate <= :endDate
        GROUP BY entryDate
        ORDER BY entryDate ASC
        """,
    )
    suspend fun getYearDayAggregatesOnce(
        startDate: String,
        endDate: String,
    ): List<com.ayomidade.journal.android.model.InsightsDayAggregate>

    @Query(
        """
        SELECT DISTINCT substr(entryDate, 1, 4)
        FROM entries
        WHERE hidden = 0
          AND (kind != 'LETTER' OR openedAt IS NOT NULL)
        ORDER BY 1 DESC
        """,
    )
    suspend fun getYearsWithEntriesOnce(): List<String>

    @Query(
        """
        SELECT COUNT(*)
        FROM entries
        WHERE hidden = 0
          AND kind = 'LETTER'
          AND openedAt IS NOT NULL
          AND openedAt >= :startUtcMillis
          AND openedAt <= :endUtcMillis
        """,
    )
    suspend fun countOpenedLettersInRange(
        startUtcMillis: Long,
        endUtcMillis: Long,
    ): Int
}

data class LetterSummaryRow(
    val id: Long,
    val uuid: String,
    val entryDate: String,
    val sealedUntil: String?,
    val sealedAt: Long?,
    val openedAt: Long?,
    val openedEarly: Boolean,
    val label: String?,
    val updatedAt: Long,
)
