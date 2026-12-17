package com.ayomidade.journal.android.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DraftDao {
    @Query("SELECT * FROM drafts ORDER BY updatedAt DESC LIMIT 1")
    fun observeLatestDraft(): Flow<DraftEntity?>

    @Query("SELECT * FROM drafts WHERE `key` = :key LIMIT 1")
    suspend fun getByKey(key: Long): DraftEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(draft: DraftEntity)

    @Query("DELETE FROM drafts WHERE `key` = :key")
    suspend fun deleteByKey(key: Long)

    @Query("DELETE FROM drafts")
    suspend fun deleteAll()
}
