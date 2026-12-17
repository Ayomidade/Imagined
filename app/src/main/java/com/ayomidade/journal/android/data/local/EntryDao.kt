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

    @Transaction
    @Query("SELECT * FROM entries WHERE id = :entryId LIMIT 1")
    fun observeByIdWithTags(entryId: Long): Flow<EntryWithTags?>

    @Transaction
    @Query("SELECT * FROM entries WHERE id = :entryId LIMIT 1")
    suspend fun getByIdWithTags(entryId: Long): EntryWithTags?

    @Transaction
    @Query("SELECT * FROM entries ORDER BY id ASC")
    suspend fun getAllWithTagsOnce(): List<EntryWithTags>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEntry(entry: EntryEntity): Long

    /** Uses @Update rather than REPLACE so ON DELETE CASCADE never drops child rows. */
    @Update
    suspend fun updateEntry(entry: EntryEntity)

    @Query("DELETE FROM entries WHERE id = :entryId")
    suspend fun deleteEntryById(entryId: Long)

    // Tags
    @Query("SELECT * FROM tags ORDER BY normalizedName ASC")
    fun observeAllTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags WHERE normalizedName = :normalizedName LIMIT 1")
    suspend fun findTagByNormalizedName(normalizedName: String): TagEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTag(tag: TagEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCrossRefs(crossRefs: List<EntryTagCrossRef>)

    @Query("DELETE FROM entry_tags WHERE entryId = :entryId")
    suspend fun clearTagsForEntry(entryId: Long)

    // FTS sync and lookup
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFts(fts: EntryFtsEntity)

    @Query("DELETE FROM entries_fts WHERE rowid = :entryId")
    suspend fun deleteFtsByEntryId(entryId: Long)

    @Query("DELETE FROM entries_fts")
    suspend fun clearAllFts()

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
}
