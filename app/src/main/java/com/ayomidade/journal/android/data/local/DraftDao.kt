package com.ayomidade.journal.android.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DraftDao {
    @Query(
        """
        SELECT d.* FROM drafts d
        LEFT JOIN entries e ON e.id = d.entryId
        WHERE d.`key` NOT IN (-1, -2)
          AND (d.entryId IS NULL OR (e.hidden = 0 AND (e.kind != 'LETTER' OR e.openedAt IS NOT NULL)))
        ORDER BY d.updatedAt DESC
        LIMIT 1
        """,
    )
    fun observeLatestDraft(): Flow<DraftEntity?>

    @Query("SELECT * FROM drafts WHERE `key` = :key LIMIT 1")
    suspend fun getByKey(key: Long): DraftEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(draft: DraftEntity)

    @Query("DELETE FROM drafts WHERE `key` = :key")
    suspend fun deleteByKey(key: Long)

    @Query("DELETE FROM drafts WHERE entryId IN (:entryIds)")
    suspend fun deleteByEntryIds(entryIds: List<Long>)

    @Query("DELETE FROM drafts")
    suspend fun deleteAll()
}
