package com.ayomidade.journal.android.data.local

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaException
import com.ayomidade.journal.android.media.MediaLimits
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.media.PhotoProcessor
import com.ayomidade.journal.android.media.RecordingSessionState
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.AttachmentState
import com.ayomidade.journal.android.model.AttachmentType
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.EntryAttachmentCounts
import com.ayomidade.journal.android.model.MediaStorageStats
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.UUID

data class AddPhotosResult(
    val addedCount: Int,
    val limitReached: Boolean,
    val skippedUnreadable: Int,
)

data class OrphanCleanupResult(
    val removedMediaFiles: Int,
    val removedThumbFiles: Int,
    val markedMissingCount: Int,
    val restoredFoundCount: Int,
)

class AttachmentRepository(
    context: Context,
    private val database: JournalDatabase,
    private val mediaStore: MediaStore,
    private val bitmapCache: MediaBitmapCache,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    private val appContext = context.applicationContext
    private val attachmentDao: AttachmentDao = database.attachmentDao()

    fun observeActiveForEntry(entryId: Long): Flow<List<Attachment>> =
        attachmentDao.observeActiveForEntry(entryId).map { list -> list.map { it.toDomain() } }

    fun observeActiveForEditor(
        entryId: Long?,
        isVaultNew: Boolean = false,
        draftKeyOverride: Long? = null,
    ): Flow<List<Attachment>> {
        val draftKey = draftKeyOverride ?: Draft.keyFor(entryId, isVaultNew)
        return attachmentDao.observeActiveForEditor(entryId, draftKey).map { list -> list.map { it.toDomain() } }
    }

    fun observeEntryAttachmentCounts(): Flow<Map<Long, EntryAttachmentCounts>> =
        attachmentDao.observeEntryAttachmentCounts().map { list -> list.associateBy { it.entryId } }

    fun observeHiddenEntryAttachmentCounts(): Flow<Map<Long, EntryAttachmentCounts>> =
        attachmentDao.observeHiddenEntryAttachmentCounts().map { list -> list.associateBy { it.entryId } }

    fun observeActiveCountForDraft(draftKey: Long): Flow<Int> =
        attachmentDao.observeActiveCountForDraft(draftKey)

    fun observeStorageStats(): Flow<MediaStorageStats> =
        attachmentDao.observeStorageStats()

    fun getFreeSpaceBytes(): Long = mediaStore.getFreeSpaceBytes()

    fun isLowSpace(): Boolean = mediaStore.getFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_BYTES

    suspend fun getEncryptedStorageUsedBytes(): Long = withContext(ioDispatcher) {
        mediaStore.totalStoredEncryptedBytes()
    }

    suspend fun countActiveForOwner(
        entryId: Long?,
        isVaultNew: Boolean = false,
        draftKeyOverride: Long? = null,
    ): Int = withContext(ioDispatcher) {
        attachmentDao.countActiveForOwner(entryId, draftKeyOverride ?: Draft.keyFor(entryId, isVaultNew))
    }

    suspend fun addPhotosFromUris(
        entryId: Long?,
        uris: List<Uri>,
        isVaultNew: Boolean = false,
        draftKeyOverride: Long? = null,
    ): AddPhotosResult = withContext(ioDispatcher) {
        if (uris.isEmpty()) return@withContext AddPhotosResult(0, limitReached = false, skippedUnreadable = 0)
        ensureEnoughFreeSpace()
        val draftKey = draftKeyOverride ?: Draft.keyFor(entryId, isVaultNew)
        val currentCount = attachmentDao.countActiveForOwner(entryId, draftKey)
        val remaining = (MediaLimits.MAX_ATTACHMENTS_PER_ENTRY - currentCount).coerceAtLeast(0)
        if (remaining == 0) {
            return@withContext AddPhotosResult(0, limitReached = true, skippedUnreadable = 0)
        }

        val accepted = uris.take(remaining)
        var limitReached = uris.size > remaining
        var added = 0
        var skipped = 0

        for (uri in accepted) {
            ensureEnoughFreeSpace()
            try {
                addPhotoFromStream(entryId, isVaultNew, draftKeyOverride) { appContext.contentResolver.openInputStream(uri) }
                added++
            } catch (_: MediaException.LimitReached) {
                limitReached = true
                break
            } catch (_: MediaException.UnreadablePhoto) {
                skipped++
            } catch (_: MediaException.TooLarge) {
                skipped++
            }
        }

        AddPhotosResult(addedCount = added, limitReached = limitReached, skippedUnreadable = skipped)
    }

    suspend fun addPhotoFromCameraFile(
        entryId: Long?,
        tempFile: File,
        isVaultNew: Boolean = false,
        draftKeyOverride: Long? = null,
    ): Attachment = withContext(ioDispatcher) {
        try {
            if (!tempFile.exists() || tempFile.length() <= 0L) {
                throw MediaException.UnreadablePhoto("Captured photo file is empty")
            }
            addPhotoFromStream(entryId, isVaultNew, draftKeyOverride) { FileInputStream(tempFile) }
        } finally {
            mediaStore.overwriteAndDelete(tempFile)
        }
    }

    suspend fun addPhotoFromStream(
        entryId: Long?,
        isVaultNew: Boolean = false,
        draftKeyOverride: Long? = null,
        openStream: () -> InputStream?,
    ): Attachment = withContext(ioDispatcher) {
        ensureEnoughFreeSpace()
        val draftKey = draftKeyOverride ?: Draft.keyFor(entryId, isVaultNew)
        if (attachmentDao.countActiveForOwner(entryId, draftKey) >= MediaLimits.MAX_ATTACHMENTS_PER_ENTRY) {
            throw MediaException.LimitReached()
        }

        val processed = PhotoProcessor.processPhoto(openStream)
        val uuid = UUID.randomUUID().toString()
        var wroteFiles = false
        try {
            mediaStore.writeMediaBytes(uuid, processed.jpegBytes)
            mediaStore.writeThumbnailBytes(uuid, processed.thumbnailBytes)
            wroteFiles = true

            val entity = AttachmentEntity(
                uuid = uuid,
                entryId = null,
                draftKey = draftKey,
                type = AttachmentType.PHOTO.storageValue,
                mimeType = processed.mimeType,
                byteSize = processed.jpegBytes.size.toLong(),
                durationMs = null,
                width = processed.width,
                height = processed.height,
                sha256 = processed.sha256,
                createdAt = clockMillis(),
                state = AttachmentState.ACTIVE.storageValue,
            )
            val id = insertEnforcingLimit(entryId, draftKey, entity)
            entity.copy(id = id).toDomain()
        } catch (e: Throwable) {
            if (wroteFiles) {
                mediaStore.deleteMediaAndThumb(uuid)
            }
            throw e
        }
    }

    suspend fun addVoiceNoteFromTempFile(
        entryId: Long?,
        tempFile: File,
        durationMs: Long,
        isVaultNew: Boolean = false,
        draftKeyOverride: Long? = null,
    ): Attachment = withContext(ioDispatcher) {
        try {
            ensureEnoughFreeSpace()
            if (!tempFile.exists() || tempFile.length() <= 0L) {
                throw MediaException.IoError("Recorded audio file is empty")
            }
            val length = tempFile.length()
            if (length > MediaLimits.MAX_AUDIO_BYTES) {
                throw MediaException.TooLarge("Voice note exceeds 25 MB limit")
            }
            if (durationMs > MediaLimits.MAX_AUDIO_DURATION_MS) {
                throw MediaException.AudioTooLong("Voice note exceeds 60 minute limit")
            }
            val draftKey = draftKeyOverride ?: Draft.keyFor(entryId, isVaultNew)
            if (attachmentDao.countActiveForOwner(entryId, draftKey) >= MediaLimits.MAX_ATTACHMENTS_PER_ENTRY) {
                throw MediaException.LimitReached()
            }

            val uuid = UUID.randomUUID().toString()
            var wroteFile = false
            try {
                val sha256 = FileInputStream(tempFile).use { input ->
                    mediaStore.writeMediaFromStream(uuid, input, length)
                }
                wroteFile = true

                val entity = AttachmentEntity(
                    uuid = uuid,
                    entryId = null,
                    draftKey = draftKey,
                    type = AttachmentType.AUDIO.storageValue,
                    mimeType = MIME_AUDIO_MP4,
                    byteSize = length,
                    durationMs = durationMs.coerceIn(1L, MediaLimits.MAX_AUDIO_DURATION_MS),
                    width = null,
                    height = null,
                    sha256 = sha256,
                    createdAt = clockMillis(),
                    state = AttachmentState.ACTIVE.storageValue,
                )
                val id = insertEnforcingLimit(entryId, draftKey, entity)
                entity.copy(id = id).toDomain()
            } catch (e: Throwable) {
                if (wroteFile) {
                    mediaStore.deleteMediaAndThumb(uuid)
                }
                throw e
            }
        } finally {
            mediaStore.overwriteAndDelete(tempFile)
            val sessionDir = tempFile.parentFile
            if (sessionDir != null &&
                sessionDir.parentFile?.name == com.ayomidade.journal.android.media.AudioSegmentStore.DIR_SESSIONS
            ) {
                val stateFile = File(sessionDir, com.ayomidade.journal.android.media.AudioSegmentStore.STATE_FILE_NAME)
                if (stateFile.isFile) {
                    mediaStore.overwriteAndDelete(stateFile)
                }
                if (sessionDir.list().isNullOrEmpty()) {
                    sessionDir.delete()
                }
            }
        }
    }

    /**
     * Recovers an unfinished or unattached recording session by joining segments if needed,
     * encrypting the audio into the encrypted media store, attaching it to the session's target
     * entry/draft (or new entry draft if full/missing), and then overwriting and deleting temp files.
     * If joining fails, keeps all segment files intact and rethrows so the user can retry later.
     */
    suspend fun recoverVoiceNoteSession(
        session: RecordingSessionState,
        segmentStore: com.ayomidade.journal.android.media.AudioSegmentStore = mediaStore.audioSegmentStore,
        segmentJoiner: com.ayomidade.journal.android.media.SegmentJoiner =
            com.ayomidade.journal.android.media.MediaMuxerSegmentJoiner(),
    ): Attachment = withContext(ioDispatcher) {
        ensureEnoughFreeSpace()
        val sessionDir = segmentStore.sessionDir(session.sessionId)
        val existingJoined = session.joinedFileName?.let { File(sessionDir, it) }
            ?.takeIf { it.isFile && it.length() > 0L }

        val targetFile: File
        val durationMs: Long
        if (existingJoined != null) {
            targetFile = existingJoined
            durationMs = session.accumulatedActiveMs.coerceIn(1L, MediaLimits.MAX_AUDIO_DURATION_MS)
        } else {
            val segments = segmentStore.listValidSegments(session)
            if (segments.isEmpty()) {
                segmentStore.overwriteAndDeleteSession(session.sessionId)
                throw MediaException.IoError("No recoverable audio segments found")
            }
            val joinedFile = segmentStore.joinedOutputFile(session.sessionId)
            val joinedDuration = try {
                segmentJoiner.joinSegments(segments, joinedFile)
            } catch (e: Throwable) {
                // Keep all segments intact for retry on next launch.
                runCatching {
                    segmentStore.writeState(
                        session.copy(status = com.ayomidade.journal.android.media.RecordingSessionStatus.NEEDS_JOIN.name),
                    )
                }
                throw e
            }
            targetFile = joinedFile
            durationMs = (if (session.accumulatedActiveMs > 0L) session.accumulatedActiveMs else joinedDuration)
                .coerceIn(1L, MediaLimits.MAX_AUDIO_DURATION_MS)
            runCatching {
                segmentStore.writeState(
                    session.copy(
                        accumulatedActiveMs = durationMs,
                        status = com.ayomidade.journal.android.media.RecordingSessionStatus.READY.name,
                        joinedFileName = joinedFile.name,
                    ),
                )
            }
        }

        val length = targetFile.length()
        if (length > MediaLimits.MAX_AUDIO_BYTES) {
            throw MediaException.TooLarge("Voice note exceeds 25 MB limit")
        }

        val resolvedDraftKey = when {
            session.targetDraftKey != 0L -> session.targetDraftKey
            else -> Draft.keyFor(session.targetEntryId, session.isVaultNew)
        }
        val attachment = addVoiceNoteFromTempFile(
            entryId = session.targetEntryId,
            tempFile = targetFile,
            durationMs = durationMs,
            isVaultNew = session.isVaultNew,
            draftKeyOverride = resolvedDraftKey,
        )
        segmentStore.overwriteAndDeleteSession(session.sessionId)
        attachment
    }

    suspend fun discardVoiceNoteSession(
        sessionId: String,
        segmentStore: com.ayomidade.journal.android.media.AudioSegmentStore = mediaStore.audioSegmentStore,
    ) = withContext(ioDispatcher) {
        segmentStore.overwriteAndDeleteSession(sessionId)
    }

    suspend fun markPendingDelete(attachmentId: Long) = withContext(ioDispatcher) {
        attachmentDao.markPendingDeleteById(attachmentId, clockMillis())
    }

    suspend fun undoPendingDelete(attachmentId: Long) = withContext(ioDispatcher) {
        attachmentDao.restorePendingDeleteById(attachmentId)
    }

    suspend fun purgePendingDelete(attachmentId: Long, uuid: String) = withContext(ioDispatcher) {
        val deleted = attachmentDao.deletePendingById(attachmentId)
        if (deleted > 0) {
            mediaStore.deleteMediaAndThumb(uuid)
            bitmapCache.remove(uuid)
        }
    }

    suspend fun purgeFiles(uuids: List<String>) = withContext(ioDispatcher) {
        for (uuid in uuids) {
            mediaStore.deleteMediaAndThumb(uuid)
            bitmapCache.remove(uuid)
        }
    }

    suspend fun purgeExpiredPendingDeletes(windowMs: Long = MediaLimits.UNDO_DELETE_WINDOW_MS): Int =
        withContext(ioDispatcher) {
            val cutoff = clockMillis() - windowMs
            val expired = attachmentDao.getExpiredPendingDeletes(cutoff)
            if (expired.isEmpty()) return@withContext 0
            attachmentDao.deleteByIds(expired.map { it.id })
            for (row in expired) {
                mediaStore.deleteMediaAndThumb(row.uuid)
                bitmapCache.remove(row.uuid)
            }
            expired.size
        }

    suspend fun runOrphanCleanup(): OrphanCleanupResult = withContext(ioDispatcher) {
        val allRows = attachmentDao.getAllOnce()
        val knownUuids = allRows.mapTo(HashSet(allRows.size * 2)) { it.uuid }

        var removedMedia = 0
        for (name in mediaStore.listMediaFileNames()) {
            if (name !in knownUuids) {
                mediaStore.deleteOrphanFile(isThumb = false, fileName = name)
                removedMedia++
            }
        }

        var removedThumbs = 0
        for (name in mediaStore.listThumbFileNames()) {
            if (name !in knownUuids) {
                mediaStore.deleteOrphanFile(isThumb = true, fileName = name)
                removedThumbs++
            }
        }

        var markedMissing = 0
        var restoredFound = 0
        for (row in allRows) {
            if (row.state != AttachmentState.ACTIVE.storageValue) continue
            val exists = mediaStore.mediaFileExists(row.uuid)
            if (!exists && !row.isFileMissing) {
                attachmentDao.setFileMissing(row.id, true)
                markedMissing++
            } else if (exists && row.isFileMissing) {
                attachmentDao.setFileMissing(row.id, false)
                restoredFound++
            }
        }

        OrphanCleanupResult(
            removedMediaFiles = removedMedia,
            removedThumbFiles = removedThumbs,
            markedMissingCount = markedMissing,
            restoredFoundCount = restoredFound,
        )
    }

    private suspend fun insertEnforcingLimit(
        entryId: Long?,
        draftKey: Long,
        entity: AttachmentEntity,
    ): Long = database.withTransaction {
        val count = attachmentDao.countActiveForOwner(entryId, draftKey)
        if (count >= MediaLimits.MAX_ATTACHMENTS_PER_ENTRY) {
            throw MediaException.LimitReached()
        }
        attachmentDao.insert(entity)
    }

    private fun ensureEnoughFreeSpace() {
        if (mediaStore.getFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_BYTES) {
            throw MediaException.LowSpace()
        }
    }

    companion object {
        const val MIME_AUDIO_MP4 = "audio/mp4"
    }
}

fun AttachmentEntity.toDomain(): Attachment = Attachment(
    id = id,
    uuid = uuid,
    entryId = entryId,
    draftKey = draftKey,
    type = AttachmentType.fromStorage(type),
    mimeType = mimeType,
    byteSize = byteSize,
    durationMs = durationMs,
    width = width,
    height = height,
    sha256 = sha256,
    createdAt = createdAt,
    state = AttachmentState.fromStorage(state),
    isFileMissing = isFileMissing,
)
