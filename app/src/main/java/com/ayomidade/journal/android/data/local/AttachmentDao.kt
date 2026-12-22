package com.ayomidade.journal.android.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ayomidade.journal.android.model.EntryAttachmentCounts
import com.ayomidade.journal.android.model.MediaStorageStats
import kotlinx.coroutines.flow.Flow

@Dao
interface AttachmentDao {

    @Query(
        """
        SELECT * FROM attachments
        WHERE entryId = :entryId AND state = 'ACTIVE'
        ORDER BY createdAt ASC, id ASC
        """,
    )
    fun observeActiveForEntry(entryId: Long): Flow<List<AttachmentEntity>>

    @Query(
        """
        SELECT * FROM attachments
        WHERE entryId = :entryId AND state = 'ACTIVE'
        ORDER BY createdAt ASC, id ASC
        """,
    )
    suspend fun getActiveForEntryOnce(entryId: Long): List<AttachmentEntity>

    @Query(
        """
        SELECT * FROM attachments
        WHERE ((:entryId IS NOT NULL AND entryId = :entryId) OR draftKey = :draftKey)
          AND state = 'ACTIVE'
        ORDER BY createdAt ASC, id ASC
        """,
    )
    fun observeActiveForEditor(entryId: Long?, draftKey: Long): Flow<List<AttachmentEntity>>

    @Query(
        """
        SELECT COUNT(*) FROM attachments
        WHERE ((:entryId IS NOT NULL AND entryId = :entryId) OR draftKey = :draftKey)
          AND state = 'ACTIVE'
        """,
    )
    suspend fun countActiveForOwner(entryId: Long?, draftKey: Long): Int

    @Query(
        """
        SELECT COUNT(*) FROM attachments
        WHERE draftKey = :draftKey AND state = 'ACTIVE'
        """,
    )
    fun observeActiveCountForDraft(draftKey: Long): Flow<Int>

    @Query(
        """
        SELECT * FROM attachments
        WHERE draftKey = :draftKey
        ORDER BY createdAt ASC, id ASC
        """,
    )
    suspend fun getAllForDraftOnce(draftKey: Long): List<AttachmentEntity>

    @Query(
        """
        SELECT * FROM attachments
        WHERE entryId IS NOT NULL AND state = 'ACTIVE'
        ORDER BY createdAt ASC, id ASC
        """,
    )
    suspend fun getAllActiveForEntriesOnce(): List<AttachmentEntity>

    @Query("SELECT * FROM attachments ORDER BY id ASC")
    suspend fun getAllOnce(): List<AttachmentEntity>

    @Query("SELECT * FROM attachments WHERE uuid = :uuid LIMIT 1")
    suspend fun findByUuid(uuid: String): AttachmentEntity?

    @Query("SELECT COUNT(*) FROM attachments WHERE entryId IS NOT NULL AND state = 'ACTIVE'")
    suspend fun countActiveForEntries(): Int

    @Query(
        """
        SELECT a.entryId,
               SUM(CASE WHEN a.type = 'photo' THEN 1 ELSE 0 END) AS photoCount,
               SUM(CASE WHEN a.type = 'audio' THEN 1 ELSE 0 END) AS audioCount
        FROM attachments a
        INNER JOIN entries e ON e.id = a.entryId
        WHERE a.state = 'ACTIVE' AND e.hidden = 0 AND (e.kind != 'LETTER' OR e.openedAt IS NOT NULL)
        GROUP BY a.entryId
        """,
    )
    fun observeEntryAttachmentCounts(): Flow<List<EntryAttachmentCounts>>

    @Query(
        """
        SELECT a.entryId,
               SUM(CASE WHEN a.type = 'photo' THEN 1 ELSE 0 END) AS photoCount,
               SUM(CASE WHEN a.type = 'audio' THEN 1 ELSE 0 END) AS audioCount
        FROM attachments a
        INNER JOIN entries e ON e.id = a.entryId
        WHERE a.state = 'ACTIVE' AND e.hidden = 1
        GROUP BY a.entryId
        """,
    )
    fun observeHiddenEntryAttachmentCounts(): Flow<List<EntryAttachmentCounts>>

    @Query(
        """
        SELECT entryId,
               SUM(CASE WHEN type = 'photo' THEN 1 ELSE 0 END) AS photoCount,
               SUM(CASE WHEN type = 'audio' THEN 1 ELSE 0 END) AS audioCount
        FROM attachments
        WHERE entryId IN (:entryIds) AND state = 'ACTIVE'
        GROUP BY entryId
        """,
    )
    suspend fun getCountsForEntries(entryIds: List<Long>): List<EntryAttachmentCounts>

    @Query(
        """
        SELECT * FROM attachments
        WHERE entryId IN (:entryIds) AND state = 'ACTIVE'
        ORDER BY entryId ASC, createdAt ASC, id ASC
        """,
    )
    suspend fun getActiveForEntries(entryIds: List<Long>): List<AttachmentEntity>

    @Query(
        """
        SELECT * FROM attachments
        WHERE entryId IN (:entryIds)
        ORDER BY id ASC
        """,
    )
    suspend fun getAllForEntries(entryIds: List<Long>): List<AttachmentEntity>

    @Query("DELETE FROM attachments WHERE entryId IN (:entryIds)")
    suspend fun deleteAllForEntries(entryIds: List<Long>)

    @Query(
        """
        SELECT COUNT(*) AS attachmentCount,
               COALESCE(SUM(a.byteSize), 0) AS totalBytes,
               COALESCE(SUM(CASE WHEN a.type = 'audio' THEN 1 ELSE 0 END), 0) AS audioCount,
               COALESCE(SUM(CASE WHEN a.type = 'audio' THEN a.byteSize ELSE 0 END), 0) AS audioBytes
        FROM attachments a
        LEFT JOIN entries e ON e.id = a.entryId
        WHERE a.state = 'ACTIVE'
          AND (a.draftKey IS NULL OR a.draftKey NOT IN (-1, -2))
          AND (a.draftKey IS NULL OR NOT EXISTS (
              SELECT 1 FROM entries eh
              WHERE eh.id = a.draftKey
                AND (eh.hidden = 1 OR (eh.kind = 'LETTER' AND eh.openedAt IS NULL))
          ))
          AND (e.id IS NULL OR (e.hidden = 0 AND (e.kind != 'LETTER' OR e.openedAt IS NOT NULL)))
        """,
    )
    fun observeStorageStats(): Flow<MediaStorageStats>

    @Query(
        """
        SELECT COALESCE(SUM(byteSize), 0)
        FROM attachments
        WHERE entryId IS NOT NULL AND state = 'ACTIVE'
        """,
    )
    suspend fun totalActiveEntryAttachmentBytes(): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(attachment: AttachmentEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(attachments: List<AttachmentEntity>): List<Long>

    @Query("UPDATE attachments SET entryId = :entryId, draftKey = NULL WHERE draftKey = :draftKey AND state = 'ACTIVE'")
    suspend fun transferDraftToEntry(draftKey: Long, entryId: Long)

    @Query("UPDATE attachments SET state = 'PENDING_DELETE', pendingDeleteAt = :nowMillis WHERE id = :id")
    suspend fun markPendingDeleteById(id: Long, nowMillis: Long)

    @Query("UPDATE attachments SET state = 'PENDING_DELETE', pendingDeleteAt = :nowMillis WHERE entryId = :entryId AND state = 'ACTIVE'")
    suspend fun markPendingDeleteForEntry(entryId: Long, nowMillis: Long)

    @Query("UPDATE attachments SET state = 'ACTIVE', pendingDeleteAt = NULL WHERE id = :id")
    suspend fun restorePendingDeleteById(id: Long)

    @Query("UPDATE attachments SET entryId = :entryId, state = 'ACTIVE', pendingDeleteAt = NULL WHERE uuid IN (:uuids)")
    suspend fun restoreForEntryByUuids(entryId: Long, uuids: List<String>)

    @Query("SELECT * FROM attachments WHERE state = 'PENDING_DELETE' AND (pendingDeleteAt IS NULL OR pendingDeleteAt <= :cutoffMillis)")
    suspend fun getExpiredPendingDeletes(cutoffMillis: Long): List<AttachmentEntity>

    @Query("SELECT * FROM attachments WHERE state = 'PENDING_DELETE'")
    suspend fun getAllPendingDeletes(): List<AttachmentEntity>

    @Query("UPDATE attachments SET isFileMissing = :missing WHERE id = :id")
    suspend fun setFileMissing(id: Long, missing: Boolean)

    @Query("DELETE FROM attachments WHERE id = :id AND state = 'PENDING_DELETE'")
    suspend fun deletePendingById(id: Long): Int

    @Query("DELETE FROM attachments WHERE uuid IN (:uuids) AND state = 'PENDING_DELETE'")
    suspend fun deletePendingByUuids(uuids: List<String>): Int

    @Query("DELETE FROM attachments WHERE draftKey = :draftKey")
    suspend fun deleteAllForDraft(draftKey: Long)

    @Query("DELETE FROM attachments WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM attachments")
    suspend fun deleteAll()
}
