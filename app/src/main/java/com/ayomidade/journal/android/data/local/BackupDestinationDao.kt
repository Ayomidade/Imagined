package com.ayomidade.journal.android.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BackupDestinationDao {
    @Query("SELECT * FROM backup_destinations ORDER BY type ASC, id ASC")
    fun observeAll(): Flow<List<BackupDestinationEntity>>

    @Query("SELECT * FROM backup_destinations ORDER BY type ASC, id ASC")
    suspend fun getAllOnce(): List<BackupDestinationEntity>

    @Query("SELECT * FROM backup_destinations WHERE enabled = 1 ORDER BY type ASC, id ASC")
    suspend fun getEnabledOnce(): List<BackupDestinationEntity>

    @Query("SELECT * FROM backup_destinations WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): BackupDestinationEntity?

    @Query("SELECT * FROM backup_destinations WHERE uri = :uri LIMIT 1")
    suspend fun getByUri(uri: String): BackupDestinationEntity?

    @Query("SELECT COUNT(*) FROM backup_destinations WHERE uri = :uri AND id != :excludeId")
    suspend fun countByUriExcluding(uri: String, excludeId: Long): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: BackupDestinationEntity): Long

    @Query(
        """
        UPDATE backup_destinations
        SET lastAttemptAt = :attemptAt,
            lastSuccessAt = COALESCE(:successAt, lastSuccessAt),
            lastStatus = :status,
            lastSizeBytes = COALESCE(:sizeBytes, lastSizeBytes)
        WHERE id = :id
        """,
    )
    suspend fun updateRunResult(
        id: Long,
        attemptAt: Long,
        successAt: Long?,
        status: String,
        sizeBytes: Long?,
    )

    @Query("UPDATE backup_destinations SET enabled = :enabled WHERE id = :id")
    suspend fun updateEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE backup_destinations SET keepCount = :keepCount WHERE id = :id")
    suspend fun updateKeepCount(id: Long, keepCount: Int)

    @Query(
        """
        UPDATE backup_destinations
        SET uri = :uri, label = :label, lastStatus = :status
        WHERE id = :id
        """,
    )
    suspend fun updateUriAndLabel(id: Long, uri: String, label: String, status: String)

    @Query("DELETE FROM backup_destinations WHERE id = :id")
    suspend fun deleteById(id: Long)
}
