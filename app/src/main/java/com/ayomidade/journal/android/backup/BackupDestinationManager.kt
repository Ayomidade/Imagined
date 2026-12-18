package com.ayomidade.journal.android.backup

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.DocumentsContract
import com.ayomidade.journal.android.data.local.BackupDestinationRepository
import com.ayomidade.journal.android.media.MediaLimits
import com.ayomidade.journal.android.media.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

sealed interface AddDestinationResult {
    data class Added(val destination: BackupDestination) : AddDestinationResult
    data class Duplicate(val existing: BackupDestination) : AddDestinationResult
    data object PermissionDenied : AddDestinationResult
}

sealed interface RelinkDestinationResult {
    data class Updated(val destination: BackupDestination) : RelinkDestinationResult
    data object NotFound : RelinkDestinationResult
    data object Duplicate : RelinkDestinationResult
    data object PermissionDenied : RelinkDestinationResult
}

/**
 * Coordinates safe, offline-only backups to user-chosen SAF folders and linked cloud files.
 *
 * Writes always stage and decrypt-verify the full archive once in app cache before touching any
 * destination, verify copied bytes by SHA-256 read-back whenever the provider permits reading,
 * rotate only validated backup files matching Velora's naming pattern, and clean up temporary
 * or partial files on failure or cancellation.
 */
class BackupDestinationManager(
    context: Context,
    private val backupManager: BackupManager,
    private val repository: BackupDestinationRepository,
    private val storage: BackupDestinationStorage = SafBackupDestinationStorage(context),
    private val stagingDir: File = File(context.applicationContext.cacheDir, MediaStore.DIR_BACKUP_STAGING),
    private val freeSpaceBytesProvider: (() -> Long)? = null,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onAfterCopyChunkForTest: (suspend (Long) -> Unit)? = null,
) {
    suspend fun addFolder(treeUri: Uri, fallbackLabel: String): AddDestinationResult =
        withContext(ioDispatcher) {
            addDestinationInternal(treeUri, BackupDestinationType.LOCAL_FOLDER, fallbackLabel)
        }

    suspend fun linkCloudFile(docUri: Uri, fallbackLabel: String): AddDestinationResult =
        withContext(ioDispatcher) {
            addDestinationInternal(docUri, BackupDestinationType.CLOUD_FILE, fallbackLabel)
        }

    private suspend fun addDestinationInternal(
        uri: Uri,
        type: BackupDestinationType,
        fallbackLabel: String,
    ): AddDestinationResult {
        val uriString = uri.toString()
        val existing = repository.getByUri(uriString)
        if (existing != null) {
            return AddDestinationResult.Duplicate(existing)
        }
        if (!storage.takePersistablePermission(uri)) {
            return AddDestinationResult.PermissionDenied
        }
        val label = storage.resolveDisplayLabel(uri, type)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: fallbackLabel
        val inserted = repository.insert(
            type = type,
            label = label,
            uri = uriString,
            keepCount = BackupDestination.DEFAULT_KEEP_COUNT,
            enabled = true,
        )
        return AddDestinationResult.Added(inserted)
    }

    suspend fun relinkDestination(
        id: Long,
        newUri: Uri,
        fallbackLabel: String,
    ): RelinkDestinationResult = withContext(ioDispatcher) {
        val existing = repository.getById(id) ?: return@withContext RelinkDestinationResult.NotFound
        val newUriString = newUri.toString()
        if (repository.isUriUsedByOther(newUriString, excludeId = id)) {
            return@withContext RelinkDestinationResult.Duplicate
        }
        if (!storage.takePersistablePermission(newUri)) {
            return@withContext RelinkDestinationResult.PermissionDenied
        }
        val label = storage.resolveDisplayLabel(newUri, existing.type)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: fallbackLabel
        repository.updateUriAndLabel(
            id = id,
            uri = newUriString,
            label = label,
            status = BackupDestinationStatus.NEVER_RUN,
        )
        if (existing.uri != newUriString && !repository.isUriUsedByOther(existing.uri, excludeId = id)) {
            storage.releasePersistablePermission(Uri.parse(existing.uri))
        }
        val updated = repository.getById(id) ?: return@withContext RelinkDestinationResult.NotFound
        RelinkDestinationResult.Updated(updated)
    }

    suspend fun removeDestination(id: Long) = withContext(ioDispatcher) {
        val existing = repository.getById(id) ?: return@withContext
        repository.deleteById(id)
        if (!repository.isUriUsedByOther(existing.uri, excludeId = id)) {
            storage.releasePersistablePermission(Uri.parse(existing.uri))
        }
    }

    suspend fun setEnabled(id: Long, enabled: Boolean) = withContext(ioDispatcher) {
        repository.setEnabled(id, enabled)
    }

    suspend fun setKeepCount(id: Long, keepCount: Int) = withContext(ioDispatcher) {
        repository.setKeepCount(id, keepCount)
    }

    suspend fun backUpToAllEnabled(
        passphrase: CharArray,
        onProgress: (BackupProgress) -> Unit = {},
    ): BackupAllResult {
        val targets = repository.getEnabledOnce()
        return backUpToTargets(targets, passphrase, onProgress)
    }

    suspend fun backUpToDestination(
        destinationId: Long,
        passphrase: CharArray,
        onProgress: (BackupProgress) -> Unit = {},
    ): BackupAllResult {
        val target = repository.getById(destinationId)
        val targets = if (target != null) listOf(target) else emptyList()
        return backUpToTargets(targets, passphrase, onProgress)
    }

    private suspend fun backUpToTargets(
        targets: List<BackupDestination>,
        passphrase: CharArray,
        onProgress: (BackupProgress) -> Unit,
    ): BackupAllResult = withContext(ioDispatcher) {
        val passCopy = passphrase.copyOf()
        passphrase.fill('\u0000')
        if (targets.isEmpty()) {
            passCopy.fill('\u0000')
            return@withContext BackupAllResult(
                outcomes = emptyList(),
                createdAt = clockMillis(),
                entryCount = 0,
                tagCount = 0,
                attachmentCount = 0,
            )
        }

        stagingDir.mkdirs()
        val stagingFile = File(stagingDir, "stage-${UUID.randomUUID()}.${BackupManager.FILE_EXTENSION}")
        try {
            val estimate = backupManager.estimateExport()
            val freeBytes = availableStagingFreeSpaceBytes()
            if (freeBytes < estimate.estimatedTotalBytes + MediaLimits.BACKUP_SPACE_HEADROOM_BYTES) {
                throw BackupException.InsufficientSpace()
            }

            val staged = backupManager.exportVerifiedStagingFile(
                stagingFile = stagingFile,
                passphrase = passCopy,
                onProgress = onProgress,
            )

            val outcomes = ArrayList<DestinationRunOutcome>(targets.size)
            for (destination in targets) {
                coroutineContext.ensureActive()
                val outcome = when (destination.type) {
                    BackupDestinationType.LOCAL_FOLDER ->
                        writeToLocalFolder(destination, stagingFile, staged, onProgress)
                    BackupDestinationType.CLOUD_FILE ->
                        writeToCloudFile(destination, stagingFile, staged, onProgress)
                }
                outcomes.add(outcome)
            }

            val result = BackupAllResult(
                outcomes = outcomes,
                createdAt = staged.exportResult.createdAt,
                entryCount = staged.exportResult.entryCount,
                tagCount = staged.exportResult.tagCount,
                attachmentCount = staged.exportResult.attachmentCount,
            )
            if (result.anySucceeded) {
                backupManager.recordBackupCompleted(
                    atMillis = staged.exportResult.createdAt,
                    visibleEntryCount = staged.visibleEntryCount,
                )
            }
            result
        } finally {
            passCopy.fill('\u0000')
            stagingFile.delete()
        }
    }

    private suspend fun writeToLocalFolder(
        destination: BackupDestination,
        stagingFile: File,
        staged: StagedBackup,
        onProgress: (BackupProgress) -> Unit,
    ): DestinationRunOutcome {
        val attemptAt = clockMillis()
        val treeUri = Uri.parse(destination.uri)
        if (!storage.hasPersistedReadWritePermission(treeUri)) {
            return recordFailure(
                destination = destination,
                attemptAt = attemptAt,
                status = BackupDestinationStatus.NEEDS_ATTENTION,
                isPermissionLost = true,
            )
        }

        val existingNames = try {
            storage.listFolderChildren(treeUri).mapTo(HashSet()) { it.displayName }
        } catch (_: SecurityException) {
            return recordFailure(
                destination = destination,
                attemptAt = attemptAt,
                status = BackupDestinationStatus.NEEDS_ATTENTION,
                isPermissionLost = true,
            )
        } catch (_: Exception) {
            emptySet()
        }

        var collision = 0
        var displayName = BackupManager.timestampedBackupFileName(staged.exportResult.createdAt, collision)
        while (displayName in existingNames && collision < MAX_COLLISION_ATTEMPTS) {
            collision++
            displayName = BackupManager.timestampedBackupFileName(staged.exportResult.createdAt, collision)
        }

        val createdUri = try {
            storage.createFolderFile(treeUri, BackupManager.MIME_TYPE, displayName)
        } catch (_: SecurityException) {
            return recordFailure(
                destination = destination,
                attemptAt = attemptAt,
                status = BackupDestinationStatus.NEEDS_ATTENTION,
                isPermissionLost = true,
            )
        } catch (e: Exception) {
            return recordFailure(
                destination = destination,
                attemptAt = attemptAt,
                status = BackupDestinationStatus.FAILED,
                isTransientError = true,
                isInsufficientSpace = isNoSpaceError(e),
            )
        } ?: return recordFailure(
            destination = destination,
            attemptAt = attemptAt,
            status = BackupDestinationStatus.FAILED,
            isTransientError = true,
        )

        var wroteCleanly = false
        try {
            val out = storage.openOutputStream(createdUri, "w")
                ?: throw IOException("Could not open folder output stream")
            out.use { rawOut ->
                copyFileToStream(stagingFile, rawOut, staged.sizeBytes, onProgress)
            }
            wroteCleanly = true
        } catch (e: CancellationException) {
            storage.deleteDocument(createdUri)
            throw e
        } catch (_: SecurityException) {
            storage.deleteDocument(createdUri)
            return recordFailure(
                destination = destination,
                attemptAt = attemptAt,
                status = BackupDestinationStatus.NEEDS_ATTENTION,
                isPermissionLost = true,
            )
        } catch (e: Throwable) {
            storage.deleteDocument(createdUri)
            return recordFailure(
                destination = destination,
                attemptAt = attemptAt,
                status = BackupDestinationStatus.FAILED,
                isTransientError = !isNoSpaceError(e),
                isInsufficientSpace = isNoSpaceError(e),
            )
        }

        if (!wroteCleanly) {
            storage.deleteDocument(createdUri)
            return recordFailure(
                destination = destination,
                attemptAt = attemptAt,
                status = BackupDestinationStatus.FAILED,
                isTransientError = true,
            )
        }

        onProgress(
            BackupProgress(
                stage = BackupStage.VERIFYING_BACKUP,
                bytesProcessed = 0L,
                totalBytes = staged.sizeBytes,
                isCancellable = true,
            ),
        )
        val verification = try {
            verifyCopiedDocument(createdUri, staged.sizeBytes, staged.sha256Hex, onProgress)
        } catch (e: CancellationException) {
            storage.deleteDocument(createdUri)
            throw e
        }

        val finalStatus = when (verification) {
            VerificationOutcome.MATCH -> BackupDestinationStatus.VERIFIED
            VerificationOutcome.UNREADABLE -> BackupDestinationStatus.SAVED_UNVERIFIED
            VerificationOutcome.MISMATCH -> {
                storage.deleteDocument(createdUri)
                return recordFailure(
                    destination = destination,
                    attemptAt = attemptAt,
                    status = BackupDestinationStatus.FAILED,
                    isTransientError = true,
                )
            }
        }

        repository.updateRunResult(
            id = destination.id,
            attemptAt = attemptAt,
            successAt = attemptAt,
            status = finalStatus,
            sizeBytes = staged.sizeBytes,
        )

        val rotated = runCatching {
            rotateFolderBackups(
                treeUri = treeUri,
                keepCount = BackupDestination.clampKeepCount(destination.keepCount),
                protectedUri = createdUri,
            )
        }.getOrDefault(0)

        return DestinationRunOutcome(
            destinationId = destination.id,
            destinationLabel = destination.label,
            type = destination.type,
            status = finalStatus,
            sizeBytes = staged.sizeBytes,
            rotatedCount = rotated,
        )
    }

    private suspend fun writeToCloudFile(
        destination: BackupDestination,
        stagingFile: File,
        staged: StagedBackup,
        onProgress: (BackupProgress) -> Unit,
    ): DestinationRunOutcome {
        val attemptAt = clockMillis()
        val docUri = Uri.parse(destination.uri)
        if (!storage.hasPersistedReadWritePermission(docUri)) {
            return recordFailure(
                destination = destination,
                attemptAt = attemptAt,
                status = BackupDestinationStatus.NEEDS_ATTENTION,
                isPermissionLost = true,
            )
        }

        val rollbackFile = tryCaptureRollbackCopy(docUri)
        try {
            val out = try {
                storage.openOutputStream(docUri, "wt")
            } catch (_: SecurityException) {
                return recordFailure(
                    destination = destination,
                    attemptAt = attemptAt,
                    status = BackupDestinationStatus.NEEDS_ATTENTION,
                    isPermissionLost = true,
                )
            } catch (_: FileNotFoundException) {
                return recordFailure(
                    destination = destination,
                    attemptAt = attemptAt,
                    status = BackupDestinationStatus.NEEDS_ATTENTION,
                    isPermissionLost = true,
                )
            } catch (_: UnsupportedOperationException) {
                return recordFailure(
                    destination = destination,
                    attemptAt = attemptAt,
                    status = BackupDestinationStatus.NEEDS_ATTENTION,
                )
            } catch (_: IllegalArgumentException) {
                return recordFailure(
                    destination = destination,
                    attemptAt = attemptAt,
                    status = BackupDestinationStatus.NEEDS_ATTENTION,
                )
            } catch (e: IOException) {
                return recordFailure(
                    destination = destination,
                    attemptAt = attemptAt,
                    status = BackupDestinationStatus.NEEDS_ATTENTION,
                    isInsufficientSpace = isNoSpaceError(e),
                )
            } ?: return recordFailure(
                destination = destination,
                attemptAt = attemptAt,
                status = BackupDestinationStatus.NEEDS_ATTENTION,
            )

            try {
                out.use { rawOut ->
                    copyFileToStream(stagingFile, rawOut, staged.sizeBytes, onProgress)
                }
            } catch (e: CancellationException) {
                if (rollbackFile != null) {
                    restoreRollback(docUri, rollbackFile)
                }
                throw e
            } catch (_: SecurityException) {
                if (rollbackFile != null) {
                    restoreRollback(docUri, rollbackFile)
                }
                return recordFailure(
                    destination = destination,
                    attemptAt = attemptAt,
                    status = BackupDestinationStatus.NEEDS_ATTENTION,
                    isPermissionLost = true,
                )
            } catch (e: Throwable) {
                if (rollbackFile != null) {
                    restoreRollback(docUri, rollbackFile)
                }
                return recordFailure(
                    destination = destination,
                    attemptAt = attemptAt,
                    status = BackupDestinationStatus.NEEDS_ATTENTION,
                    isInsufficientSpace = isNoSpaceError(e),
                )
            }

            onProgress(
                BackupProgress(
                    stage = BackupStage.VERIFYING_BACKUP,
                    bytesProcessed = 0L,
                    totalBytes = staged.sizeBytes,
                    isCancellable = true,
                ),
            )
            val verification = try {
                verifyCopiedDocument(docUri, staged.sizeBytes, staged.sha256Hex, onProgress)
            } catch (e: CancellationException) {
                if (rollbackFile != null) {
                    restoreRollback(docUri, rollbackFile)
                }
                throw e
            }

            val finalStatus = when (verification) {
                VerificationOutcome.MATCH -> BackupDestinationStatus.VERIFIED
                VerificationOutcome.UNREADABLE -> BackupDestinationStatus.SAVED_UNVERIFIED
                VerificationOutcome.MISMATCH -> {
                    if (rollbackFile != null) {
                        restoreRollback(docUri, rollbackFile)
                    }
                    return recordFailure(
                        destination = destination,
                        attemptAt = attemptAt,
                        status = BackupDestinationStatus.FAILED,
                        isTransientError = true,
                    )
                }
            }

            repository.updateRunResult(
                id = destination.id,
                attemptAt = attemptAt,
                successAt = attemptAt,
                status = finalStatus,
                sizeBytes = staged.sizeBytes,
            )
            return DestinationRunOutcome(
                destinationId = destination.id,
                destinationLabel = destination.label,
                type = destination.type,
                status = finalStatus,
                sizeBytes = staged.sizeBytes,
            )
        } finally {
            rollbackFile?.delete()
        }
    }

    /**
     * Keeps the newest [keepCount] files matching Velora's naming pattern AND having a valid
     * Velora backup header. Files that do not match the name or cannot be verified are never touched.
     */
    internal fun rotateFolderBackups(
        treeUri: Uri,
        keepCount: Int,
        protectedUri: Uri,
    ): Int {
        val clampedKeep = BackupDestination.clampKeepCount(keepCount)
        val children = storage.listFolderChildren(treeUri)
        val protectedStr = protectedUri.toString()
        val candidates = children
            .filter { doc ->
                doc.mimeType != DocumentsContract.Document.MIME_TYPE_DIR &&
                    isBackupFileName(doc.displayName)
            }
            .sortedWith(
                compareByDescending<StoredDocument> { it.uri.toString() == protectedStr }
                    .thenByDescending { it.lastModified }
                    .thenByDescending { it.displayName },
            )

        val validBackups = ArrayList<StoredDocument>(candidates.size)
        for (doc in candidates) {
            if (doc.uri.toString() == protectedStr) {
                validBackups.add(doc)
                continue
            }
            val isValid = runCatching {
                storage.openInputStream(doc.uri)?.use { stream ->
                    backupManager.isValidBackupHeader(stream)
                } ?: false
            }.getOrDefault(false)
            if (isValid) {
                validBackups.add(doc)
            }
        }

        if (validBackups.size <= clampedKeep) return 0
        var deleted = 0
        for (index in clampedKeep until validBackups.size) {
            val stale = validBackups[index]
            if (stale.uri.toString() == protectedStr) continue
            if (storage.deleteDocument(stale.uri)) {
                deleted++
            }
        }
        return deleted
    }

    private suspend fun copyFileToStream(
        source: File,
        rawOut: java.io.OutputStream,
        totalBytes: Long,
        onProgress: (BackupProgress) -> Unit,
    ) {
        val ctx = kotlin.coroutines.coroutineContext
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        var copied = 0L
        BufferedInputStream(FileInputStream(source), COPY_BUFFER_SIZE).use { input ->
            val bufferedOut = BufferedOutputStream(rawOut, COPY_BUFFER_SIZE)
            while (true) {
                ctx.ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                bufferedOut.write(buffer, 0, read)
                copied += read.toLong()
                onProgress(
                    BackupProgress(
                        stage = BackupStage.WRITING_BACKUP,
                        bytesProcessed = copied.coerceAtMost(totalBytes),
                        totalBytes = totalBytes,
                        isCancellable = true,
                    ),
                )
                onAfterCopyChunkForTest?.invoke(copied)
            }
            bufferedOut.flush()
        }
    }

    private suspend fun verifyCopiedDocument(
        uri: Uri,
        expectedSize: Long,
        expectedSha256Hex: String,
        onProgress: (BackupProgress) -> Unit,
    ): VerificationOutcome {
        val rawInput = try {
            storage.openInputStream(uri)
        } catch (_: SecurityException) {
            return VerificationOutcome.UNREADABLE
        } catch (_: UnsupportedOperationException) {
            return VerificationOutcome.UNREADABLE
        } catch (_: FileNotFoundException) {
            return VerificationOutcome.UNREADABLE
        } catch (_: IOException) {
            return VerificationOutcome.MISMATCH
        } ?: return VerificationOutcome.UNREADABLE

        val ctx = kotlin.coroutines.coroutineContext
        val digest = MessageDigest.getInstance("SHA-256")
        var totalRead = 0L
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        try {
            DigestInputStream(BufferedInputStream(rawInput, COPY_BUFFER_SIZE), digest).use { input ->
                while (true) {
                    ctx.ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    totalRead += read.toLong()
                    if (totalRead > expectedSize) {
                        return VerificationOutcome.MISMATCH
                    }
                    onProgress(
                        BackupProgress(
                            stage = BackupStage.VERIFYING_BACKUP,
                            bytesProcessed = totalRead.coerceAtMost(expectedSize),
                            totalBytes = expectedSize,
                            isCancellable = true,
                        ),
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            return VerificationOutcome.UNREADABLE
        } catch (_: UnsupportedOperationException) {
            return VerificationOutcome.UNREADABLE
        } catch (_: IOException) {
            return VerificationOutcome.MISMATCH
        }
        if (totalRead != expectedSize) return VerificationOutcome.MISMATCH
        val actualHex = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
        return if (actualHex.equals(expectedSha256Hex, ignoreCase = true)) {
            VerificationOutcome.MATCH
        } else {
            VerificationOutcome.MISMATCH
        }
    }

    /**
     * Best-effort encrypted snapshot of the previous cloud document before truncating it with "wt",
     * bounded by available cache space so a mid-stream write error can restore the prior copy.
     */
    private fun tryCaptureRollbackCopy(docUri: Uri): File? {
        val maxAllowed = (availableStagingFreeSpaceBytes() - MediaLimits.BACKUP_SPACE_HEADROOM_BYTES)
            .coerceAtMost(MAX_ROLLBACK_BYTES)
        if (maxAllowed <= 0L) return null
        val input = runCatching { storage.openInputStream(docUri) }.getOrNull() ?: return null
        stagingDir.mkdirs()
        val rollback = File(stagingDir, "rollback-${UUID.randomUUID()}.${BackupManager.FILE_EXTENSION}")
        return try {
            val buffer = ByteArray(COPY_BUFFER_SIZE)
            var total = 0L
            input.use { stream ->
                FileOutputStream(rollback).use { out ->
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        total += read.toLong()
                        if (total > maxAllowed) {
                            return null.also { rollback.delete() }
                        }
                        out.write(buffer, 0, read)
                    }
                }
            }
            if (total == 0L) {
                rollback.delete()
                null
            } else {
                rollback
            }
        } catch (_: Throwable) {
            rollback.delete()
            null
        }
    }

    private fun restoreRollback(docUri: Uri, rollbackFile: File) {
        if (!rollbackFile.isFile) return
        runCatching {
            val out = storage.openOutputStream(docUri, "wt") ?: return@runCatching
            out.use { rawOut ->
                FileInputStream(rollbackFile).use { input ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        rawOut.write(buffer, 0, read)
                    }
                    rawOut.flush()
                }
            }
        }
    }

    private suspend fun recordFailure(
        destination: BackupDestination,
        attemptAt: Long,
        status: BackupDestinationStatus,
        isTransientError: Boolean = false,
        isInsufficientSpace: Boolean = false,
        isPermissionLost: Boolean = false,
    ): DestinationRunOutcome {
        repository.updateRunResult(
            id = destination.id,
            attemptAt = attemptAt,
            successAt = null,
            status = status,
            sizeBytes = null,
        )
        return DestinationRunOutcome(
            destinationId = destination.id,
            destinationLabel = destination.label,
            type = destination.type,
            status = status,
            isTransientError = isTransientError,
            isInsufficientSpace = isInsufficientSpace,
            isPermissionLost = isPermissionLost,
        )
    }

    private fun availableStagingFreeSpaceBytes(): Long {
        freeSpaceBytesProvider?.let { return it() }
        return runCatching {
            stagingDir.mkdirs()
            StatFs(stagingDir.absolutePath).availableBytes
        }.getOrElse { stagingDir.usableSpace }
    }

    private fun isNoSpaceError(error: Throwable): Boolean {
        val message = error.message?.lowercase(Locale.ROOT).orEmpty()
        return error.findBackupException() is BackupException.InsufficientSpace ||
            message.contains("enospc") ||
            message.contains("no space left")
    }

    private enum class VerificationOutcome {
        MATCH,
        UNREADABLE,
        MISMATCH,
    }

    companion object {
        private const val COPY_BUFFER_SIZE = 65_536
        private const val MAX_COLLISION_ATTEMPTS = 100
        private const val MAX_ROLLBACK_BYTES = 128L * 1024L * 1024L

        val BACKUP_FILE_NAME_REGEX: Regex =
            Regex("^journal-backup-\\d{4}-\\d{2}-\\d{2}(?:-\\d{6})?(?:-\\d+)?\\.journalbackup$")

        fun isBackupFileName(displayName: String): Boolean =
            BACKUP_FILE_NAME_REGEX.matches(displayName)
    }
}
