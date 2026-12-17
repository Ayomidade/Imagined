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
    @Query("SELECT * FROM entries ORDER BY entryDate DESC, createdAt DESC, id DESC")
    fun observeAllWithTags(): Flow<List<EntryWithTags>>

    @Query("SELECT COUNT(*) FROM entries")
    fun observeEntryCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM entries")
    suspend fun countEntries(): Int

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

    // Tags
    @Query("SELECT * FROM tags ORDER BY normalizedName ASC")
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
        WHERE entries_fts MATCH :ftsQuery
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
        WHERE entryDate >= :startDate AND entryDate <= :endDate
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
        WHERE entryDate >= :startDate AND entryDate <= :endDate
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
        WHERE entryDate = :entryDate
        ORDER BY createdAt DESC, id DESC
        """,
    )
    fun observeEntriesForDate(entryDate: String): Flow<List<EntryWithTags>>

    @Transaction
    @Query("SELECT * FROM entries WHERE id IN (:entryIds)")
    suspend fun getEntriesWithTagsByIds(entryIds: List<Long>): List<EntryWithTags>

    // Tag management
    @Query(
        """
        SELECT t.id, t.uuid, t.name, t.normalizedName, COUNT(et.entryId) AS entryCount
        FROM tags t
        LEFT JOIN entry_tags et ON t.id = et.tagId
        GROUP BY t.id
        ORDER BY t.normalizedName ASC
        """,
    )
    fun observeTagsWithCounts(): Flow<List<com.ayomidade.journal.android.model.TagWithCount>>

    @Query(
        """
        SELECT t.id, t.uuid, t.name, t.normalizedName, COUNT(et.entryId) AS entryCount
        FROM tags t
        LEFT JOIN entry_tags et ON t.id = et.tagId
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
}
