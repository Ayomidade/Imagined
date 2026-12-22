package com.ayomidade.journal.android.backup

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import com.ayomidade.journal.android.BuildConfig
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.letters.LetterStatusEvaluator
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaLimits
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.media.ProfilePictureStore
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.ThemeMode
import com.ayomidade.journal.android.model.WeekStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Coordinates offline encrypted backup export (format v2 with streaming media and read-back
 * verification), inspection and media staging, atomic Merge/Replace restore, FTS index rebuild,
 * and Replace undo (including restoring swapped encrypted media files).
 */
class BackupManager(
    context: Context,
    private val database: JournalDatabase,
    private val settingsRepository: SettingsRepository,
    private val crypto: BackupCrypto = BackupCrypto(),
    private val safetySnapshotStore: SafetySnapshotStore = SafetySnapshotStore(context),
    private val mediaStore: MediaStore? = null,
    private val attachmentRepository: AttachmentRepository? = null,
    private val mediaBitmapCache: MediaBitmapCache? = null,
    private val appVersion: String = BuildConfig.VERSION_NAME,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val todayProvider: () -> CalendarDate = CalendarDate::today,
    private val onAfterRestore: suspend () -> Unit = {},
    private val profilePictureStore: ProfilePictureStore? = null,
) {
    private val appContext = context.applicationContext
    private val entryDao = database.entryDao()
    private val draftDao = database.draftDao()
    private val attachmentDao = database.attachmentDao()
    private val templateDao = database.templateDao()
    private val applier = BackupDatabaseApplier(entryDao, draftDao, attachmentDao, templateDao)

    fun suggestedFileName(): String = suggestedBackupFileName(todayProvider())

    fun hasSafetySnapshot(): Boolean = safetySnapshotStore.exists()

    fun clearStagedRestore() {
        mediaStore?.clearStaging()
        profilePictureStore?.clearStaged()
    }

    suspend fun cleanupShareCache() = withContext(ioDispatcher) {
        val dir = shareCacheDir()
        if (dir.isDirectory) {
            dir.listFiles()?.forEach { it.delete() }
        }
    }

    suspend fun estimateExport(): BackupEstimate = withContext(ioDispatcher) {
        val (entryCount, attCount, attBytes) = database.withTransaction {
            Triple(
                entryDao.countAllEntries(),
                attachmentDao.countActiveForEntries(),
                attachmentDao.totalActiveEntryAttachmentBytes(),
            )
        }
        val estimatedOverhead = entryCount.toLong() * 2_048L + attCount.toLong() * 512L + 65_536L
        val estimatedTotal = attBytes + estimatedOverhead
        val freeSpace = mediaStore?.getCacheFreeSpaceBytes() ?: appContext.cacheDir.usableSpace
        val hasEnough = freeSpace >= estimatedTotal + MediaLimits.BACKUP_SPACE_HEADROOM_BYTES
        BackupEstimate(
            entryCount = entryCount,
            attachmentCount = attCount,
            totalAttachmentBytes = attBytes,
            estimatedTotalBytes = estimatedTotal,
            freeSpaceBytes = freeSpace,
            hasEnoughSpace = hasEnough,
        )
    }

    fun hasEnoughSpaceForRestore(preview: BackupPreview): Boolean {
        val freeSpace = mediaStore?.getFreeSpaceBytes() ?: appContext.noBackupFilesDir.usableSpace
        return freeSpace >= preview.totalAttachmentBytes + MediaLimits.BACKUP_SPACE_HEADROOM_BYTES
    }

    suspend fun exportToUri(
        uri: Uri,
        passphrase: CharArray,
        onProgress: (BackupProgress) -> Unit = {},
    ): ExportResult = withContext(ioDispatcher) {
        exportInternal(
            passphrase = passphrase,
            openOutput = { openTruncatedOutputStream(uri) },
            openVerifyInput = {
                appContext.contentResolver.openInputStream(uri) ?: throw BackupException.IoError()
            },
            onProgress = onProgress,
            checkCacheSpace = false,
        )
    }

    suspend fun exportForShare(
        passphrase: CharArray,
        onProgress: (BackupProgress) -> Unit = {},
    ): Pair<Uri, ExportResult> = withContext(ioDispatcher) {
        val shareDir = shareCacheDir().apply { mkdirs() }
        shareDir.listFiles()?.forEach { it.delete() }
        val targetFile = File(shareDir, suggestedFileName())
        try {
            val result = exportInternal(
                passphrase = passphrase,
                openOutput = { FileOutputStream(targetFile) },
                openVerifyInput = { FileInputStream(targetFile) },
                onProgress = onProgress,
            )
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                targetFile,
            )
            uri to result
        } catch (e: Throwable) {
            targetFile.delete()
            throw e
        }
    }

    fun isValidBackupHeader(input: InputStream): Boolean {
        return try {
            crypto.readHeader(input)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun exportToFile(
        file: File,
        passphrase: CharArray,
        onProgress: (BackupProgress) -> Unit = {},
    ): ExportResult = withContext(ioDispatcher) {
        try {
            exportInternal(
                passphrase = passphrase,
                openOutput = { FileOutputStream(file) },
                openVerifyInput = { FileInputStream(file) },
                onProgress = onProgress,
            )
        } catch (e: CancellationException) {
            file.delete()
            throw e
        }
    }

    /**
     * Writes and decrypt-verifies a complete encrypted backup into [stagingFile] without recording
     * lastBackupAt yet. Computes the SHA-256 of the exact ciphertext bytes so destination copies can
     * be read back and verified against it. Always deletes [stagingFile] on failure or cancellation.
     */
    suspend fun exportVerifiedStagingFile(
        stagingFile: File,
        passphrase: CharArray,
        onProgress: (BackupProgress) -> Unit = {},
    ): StagedBackup = withContext(ioDispatcher) {
        stagingFile.parentFile?.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
        var visibleCount = 0
        try {
            val result = exportInternal(
                passphrase = passphrase,
                openOutput = { DigestOutputStream(FileOutputStream(stagingFile), digest) },
                openVerifyInput = { FileInputStream(stagingFile) },
                onProgress = onProgress,
                checkCacheSpace = true,
                recordBackup = false,
                onVisibleCountCaptured = { visibleCount = it },
            )
            val hex = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
            StagedBackup(
                exportResult = result,
                visibleEntryCount = visibleCount,
                sizeBytes = stagingFile.length(),
                sha256Hex = hex,
            )
        } catch (e: Throwable) {
            stagingFile.delete()
            throw e
        }
    }

    suspend fun recordBackupCompleted(atMillis: Long, visibleEntryCount: Int) {
        settingsRepository.recordBackup(atMillis, visibleEntryCount)
    }

    /**
     * Dry-run verification ("Test a backup") from any SAF document URI.
     * Decrypts and validates every chunk and every attachment SHA-256 without modifying the
     * database, DataStore, media directory, or restore staging directory.
     */
    suspend fun dryRunVerify(
        uri: Uri,
        passphrase: CharArray,
        onProgress: (BackupProgress) -> Unit = {},
    ): BackupDryRunResult = withContext(ioDispatcher) {
        val passCopy = passphrase.copyOf()
        passphrase.fill('\u0000')
        try {
            val stream = appContext.contentResolver.openInputStream(uri)
                ?: throw BackupException.IoError()
            dryRunStream(stream, passCopy, onProgress)
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw e.findBackupException() ?: BackupException.IoError(e)
        } finally {
            passCopy.fill('\u0000')
        }
    }

    /**
     * Dry-run verification from a local file. Writes nothing to disk and leaves all app state intact.
     */
    suspend fun dryRunVerifyFile(
        file: File,
        passphrase: CharArray,
        onProgress: (BackupProgress) -> Unit = {},
    ): BackupDryRunResult = withContext(ioDispatcher) {
        val passCopy = passphrase.copyOf()
        passphrase.fill('\u0000')
        try {
            dryRunStream(FileInputStream(file), passCopy, onProgress)
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw e.findBackupException() ?: BackupException.IoError(e)
        } finally {
            passCopy.fill('\u0000')
        }
    }

    suspend fun inspectBackup(
        uri: Uri,
        passphrase: CharArray,
        onProgress: (BackupProgress) -> Unit = {},
    ): ParsedBackup = withContext(ioDispatcher) {
        val passCopy = passphrase.copyOf()
        passphrase.fill('\u0000')
        try {
            val stream = appContext.contentResolver.openInputStream(uri)
                ?: throw BackupException.IoError()
            inspectStream(stream, passCopy, onProgress)
        } catch (e: CancellationException) {
            mediaStore?.clearStaging()
            profilePictureStore?.clearStaged()
            throw e
        } catch (e: BackupException) {
            mediaStore?.clearStaging()
            profilePictureStore?.clearStaged()
            throw e
        } catch (e: Exception) {
            mediaStore?.clearStaging()
            profilePictureStore?.clearStaged()
            throw e.findBackupException() ?: BackupException.IoError(e)
        } finally {
            passCopy.fill('\u0000')
        }
    }

    suspend fun inspectFile(
        file: File,
        passphrase: CharArray,
        onProgress: (BackupProgress) -> Unit = {},
        onBeforeStageAttachmentForTest: ((BackupAttachment) -> Unit)? = null,
    ): ParsedBackup = withContext(ioDispatcher) {
        val passCopy = passphrase.copyOf()
        passphrase.fill('\u0000')
        try {
            inspectStream(
                rawInput = FileInputStream(file),
                passphrase = passCopy,
                onProgress = onProgress,
                onBeforeStageAttachmentForTest = onBeforeStageAttachmentForTest,
            )
        } catch (e: CancellationException) {
            mediaStore?.clearStaging()
            profilePictureStore?.clearStaged()
            throw e
        } catch (e: BackupException) {
            mediaStore?.clearStaging()
            profilePictureStore?.clearStaged()
            throw e
        } catch (e: Exception) {
            mediaStore?.clearStaging()
            profilePictureStore?.clearStaged()
            throw e.findBackupException() ?: BackupException.IoError(e)
        } finally {
            passCopy.fill('\u0000')
        }
    }

    suspend fun applyRestore(
        parsed: ParsedBackup,
        mode: RestoreMode,
        applyTheme: Boolean = (mode == RestoreMode.REPLACE),
        applySettings: Boolean = applyTheme,
        recordAsLastBackup: Boolean = (mode == RestoreMode.REPLACE),
        onProgress: (BackupProgress) -> Unit = {},
        onBeforeCommitForTest: (suspend () -> Unit)? = null,
        onBeforeMoveMediaForTest: (suspend () -> Unit)? = null,
    ): RestoreResult = withContext(ioDispatcher) {
        val restoredAttachments = parsed.manifest.attachments
        val store = mediaStore
        if (restoredAttachments.isNotEmpty() && store == null) {
            throw BackupException.MissingMedia()
        }

        var stagedSnapshot = false
        var swappedReplaceMedia = false
        var movedMergeUuids: List<String> = emptyList()
        var snapshotAt = 0L
        var snapshotEntryCount = 0
        var snapshotHadPicture = false

        if (mode == RestoreMode.REPLACE) {
            onProgress(BackupProgress(BackupStage.SAVING_SNAPSHOT, isCancellable = false))
            val (currentManifest, currentData) = snapshotJournal()
            snapshotAt = clockMillis()
            snapshotEntryCount = currentData.entries.count {
                !it.hidden && !LetterStatusEvaluator.isUnopenedLetter(it.kind, it.openedAt)
            }
            snapshotHadPicture = profilePictureStore?.exists() == true
            profilePictureStore?.snapshotCurrentForReplace()
            safetySnapshotStore.saveStaged(currentManifest, currentData)
            stagedSnapshot = true
        }

        onProgress(BackupProgress(BackupStage.RESTORING, isCancellable = false))
        val result = try {
            onBeforeMoveMediaForTest?.invoke()

            if (store != null) {
                when (mode) {
                    RestoreMode.REPLACE -> {
                        val expectedUuids = restoredAttachments.mapTo(HashSet()) { it.uuid }
                        store.beginReplaceMediaSwap(expectedUuids)
                        swappedReplaceMedia = true
                    }
                    RestoreMode.MERGE -> {
                        if (restoredAttachments.isNotEmpty()) {
                            val existingUuids = attachmentDao.getAllOnce().mapTo(HashSet()) { it.uuid }
                            val newUuids = restoredAttachments
                                .map { it.uuid }
                                .filter { it !in existingUuids }
                            movedMergeUuids = store.moveStagedMediaForMerge(newUuids)
                        }
                    }
                }
            }

            database.withTransaction {
                val counts = when (mode) {
                    RestoreMode.REPLACE -> applier.replaceAll(parsed.data, restoredAttachments)
                    RestoreMode.MERGE -> applier.merge(parsed.data, restoredAttachments)
                }
                applier.rebuildAndVerifyFts()
                onBeforeCommitForTest?.invoke()
                counts
            }
        } catch (e: Throwable) {
            if (swappedReplaceMedia) {
                runCatching { store?.rollbackReplaceMediaSwap() }
            }
            if (movedMergeUuids.isNotEmpty()) {
                runCatching { store?.rollbackMergedMedia(movedMergeUuids) }
            }
            if (stagedSnapshot) {
                runCatching { safetySnapshotStore.rollbackStaged() }
                runCatching { profilePictureStore?.deleteSnapshot() }
            }
            throw e
        }

        val picMeta = parsed.manifest.profilePicture
        if (profilePictureStore != null) {
            when (mode) {
                RestoreMode.REPLACE -> {
                    if (parsed.manifest.formatVersion >= 6) {
                        profilePictureStore.applyStagedForReplace(backupHasPicture = picMeta != null)
                        if (picMeta != null && profilePictureStore.exists()) {
                            settingsRepository.setProfilePictureMetadata(picMeta.sha256, picMeta.updatedAt)
                        } else {
                            settingsRepository.setProfilePictureMetadata(null, 0L)
                        }
                    } else {
                        profilePictureStore.clearStaged()
                    }
                }
                RestoreMode.MERGE -> {
                    val applied = profilePictureStore.applyStagedForMerge(backupHasPicture = picMeta != null)
                    if (applied && picMeta != null) {
                        settingsRepository.setProfilePictureMetadata(picMeta.sha256, picMeta.updatedAt)
                    }
                }
            }
        }

        if (stagedSnapshot) {
            safetySnapshotStore.commitStaged()
            store?.commitReplaceMediaSwap()
            settingsRepository.recordSafetySnapshot(
                atMillis = snapshotAt,
                entryCount = snapshotEntryCount,
                hadProfilePicture = snapshotHadPicture,
            )
        } else {
            store?.clearStaging()
        }

        mediaBitmapCache?.clear()
        attachmentRepository?.runOrphanCleanup()

        applyRestoredDataPreferences(
            data = parsed.data,
            applyTheme = applyTheme,
            applySettings = applySettings,
        )
        if (recordAsLastBackup) {
            settingsRepository.recordBackup(parsed.manifest.createdAt, entryDao.countEntries())
        }
        onAfterRestore()
        result
    }

    suspend fun undoLastRestore(
        onProgress: (BackupProgress) -> Unit = {},
    ): RestoreResult? = withContext(ioDispatcher) {
        if (!safetySnapshotStore.exists()) {
            settingsRepository.clearSafetySnapshot()
            return@withContext null
        }
        onProgress(BackupProgress(BackupStage.UNDOING_RESTORE, isCancellable = false))
        val snapshot = safetySnapshotStore.load() ?: run {
            settingsRepository.clearSafetySnapshot()
            return@withContext null
        }
        val store = mediaStore
        var swapped = false
        val result = try {
            if (store != null) {
                store.beginUndoMediaSwap()
                swapped = true
            }
            database.withTransaction {
                val counts = applier.replaceAll(snapshot.data, snapshot.manifest.attachments)
                applier.rebuildAndVerifyFts()
                counts
            }
        } catch (e: Throwable) {
            if (swapped) {
                runCatching { store?.rollbackUndoMediaSwap() }
            }
            throw e
        }

        val hadPictureBeforeReplace = settingsRepository.settings.first().safetySnapshotHadProfilePicture
        store?.commitUndoMediaSwap()
        profilePictureStore?.restoreFromSnapshot(hadPictureBeforeReplace = hadPictureBeforeReplace)
        if (hadPictureBeforeReplace && profilePictureStore?.exists() == true) {
            val snapPic = snapshot.manifest.profilePicture
            settingsRepository.setProfilePictureMetadata(snapPic?.sha256, snapPic?.updatedAt ?: 0L)
        } else {
            settingsRepository.setProfilePictureMetadata(null, 0L)
        }
        mediaBitmapCache?.clear()
        attachmentRepository?.runOrphanCleanup()

        applyRestoredDataPreferences(
            data = snapshot.data,
            applyTheme = true,
            applySettings = true,
        )
        safetySnapshotStore.delete()
        settingsRepository.clearSafetySnapshot()
        onAfterRestore()
        result
    }

    suspend fun deleteSafetySnapshot() = withContext(ioDispatcher) {
        safetySnapshotStore.delete()
        mediaStore?.deleteSafetySnapshotMedia()
        profilePictureStore?.deleteSnapshot()
        settingsRepository.clearSafetySnapshot()
    }

    private suspend fun exportInternal(
        passphrase: CharArray,
        openOutput: () -> OutputStream,
        openVerifyInput: () -> InputStream,
        onProgress: (BackupProgress) -> Unit,
        checkCacheSpace: Boolean = true,
        recordBackup: Boolean = true,
        onVisibleCountCaptured: (Int) -> Unit = {},
    ): ExportResult {
        val writePass = passphrase.copyOf()
        val verifyPass = passphrase.copyOf()
        passphrase.fill('\u0000')
        try {
            val (manifest, data) = snapshotJournal()
            val store = mediaStore
            if (manifest.attachments.isNotEmpty()) {
                if (store == null) throw BackupException.MissingMedia()
                for (att in manifest.attachments) {
                    if (!store.mediaFileExists(att.uuid)) {
                        throw BackupException.MissingMedia()
                    }
                }
            }
            if (checkCacheSpace && store != null) {
                val free = store.getCacheFreeSpaceBytes()
                if (free < manifest.totalAttachmentBytes + MediaLimits.BACKUP_SPACE_HEADROOM_BYTES) {
                    throw BackupException.InsufficientSpace()
                }
            }

            val totalBytes = manifest.totalAttachmentBytes
            onProgress(BackupProgress(BackupStage.PREPARING_KEY, 0L, totalBytes, isCancellable = true))
            val ctx = kotlin.coroutines.coroutineContext
            var writtenBytes = 0L
            openOutput().use { rawOut ->
                BufferedOutputStream(rawOut, STREAM_BUFFER_SIZE).use { buffered ->
                    val gcmOut = crypto.openEncryptingStream(buffered, writePass) {
                        ctx.ensureActive()
                        onProgress(BackupProgress(BackupStage.WRITING_BACKUP, 0L, totalBytes, isCancellable = true))
                    }
                    BackupArchive.writeArchive(
                        output = gcmOut,
                        manifest = manifest,
                        data = data,
                        includeAttachmentFiles = true,
                        openAttachmentStream = { uuid ->
                            store?.openMediaInputStream(uuid) ?: throw BackupException.MissingMedia()
                        },
                        openProfilePictureStream = if (manifest.profilePicture != null) {
                            { profilePictureStore?.openInputStream() ?: throw BackupException.MissingMedia() }
                        } else {
                            null
                        },
                        onBytesWritten = { delta ->
                            writtenBytes += delta.toLong()
                            onProgress(
                                BackupProgress(
                                    stage = BackupStage.WRITING_BACKUP,
                                    bytesProcessed = writtenBytes.coerceAtMost(totalBytes),
                                    totalBytes = totalBytes,
                                    isCancellable = true,
                                ),
                            )
                        },
                        checkCancelled = { ctx.ensureActive() },
                    )
                }
            }
            writePass.fill('\u0000')

            onProgress(BackupProgress(BackupStage.VERIFYING_BACKUP, 0L, totalBytes, isCancellable = true))
            verifyWrittenBackup(
                rawInput = openVerifyInput(),
                passphrase = verifyPass,
                expected = manifest,
                onBytesRead = { processed ->
                    onProgress(
                        BackupProgress(
                            stage = BackupStage.VERIFYING_BACKUP,
                            bytesProcessed = processed.coerceAtMost(totalBytes),
                            totalBytes = totalBytes,
                            isCancellable = true,
                        ),
                    )
                },
                checkCancelled = { ctx.ensureActive() },
            )

            val visibleCount = data.entries.count {
                !it.hidden && !LetterStatusEvaluator.isUnopenedLetter(it.kind, it.openedAt)
            }
            onVisibleCountCaptured(visibleCount)
            if (recordBackup) {
                settingsRepository.recordBackup(manifest.createdAt, visibleCount)
            }
            return ExportResult(
                entryCount = manifest.entryCount,
                tagCount = manifest.tagCount,
                attachmentCount = manifest.attachmentCount,
                createdAt = manifest.createdAt,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw e.findBackupException() ?: BackupException.IoError(e)
        } finally {
            writePass.fill('\u0000')
            verifyPass.fill('\u0000')
        }
    }

    private suspend fun inspectStream(
        rawInput: InputStream,
        passphrase: CharArray,
        onProgress: (BackupProgress) -> Unit,
        onBeforeStageAttachmentForTest: ((BackupAttachment) -> Unit)? = null,
    ): ParsedBackup {
        val ctx = kotlin.coroutines.coroutineContext
        mediaStore?.clearStaging()
        onProgress(BackupProgress(BackupStage.PREPARING_KEY, isCancellable = true))
        var totalMediaBytes = 0L
        var stagedBytes = 0L
        return rawInput.use { stream ->
            val buffered = BufferedInputStream(stream, STREAM_BUFFER_SIZE)
            val gcmIn = crypto.openDecryptingStream(buffered, passphrase) {
                ctx.ensureActive()
                onProgress(BackupProgress(BackupStage.READING_BACKUP, isCancellable = true))
            }
            BackupArchive.readAndValidate(
                input = gcmIn,
                maxSchemaVersion = JournalDatabase.VERSION,
                expectAttachmentFiles = true,
                onManifestParsed = { manifest ->
                    totalMediaBytes = manifest.totalAttachmentBytes
                    if (manifest.attachments.isNotEmpty()) {
                        val store = mediaStore ?: throw BackupException.MissingMedia()
                        val free = store.getFreeSpaceBytes()
                        if (free < manifest.totalAttachmentBytes + MediaLimits.BACKUP_SPACE_HEADROOM_BYTES) {
                            throw BackupException.InsufficientSpace()
                        }
                        onProgress(
                            BackupProgress(
                                stage = BackupStage.STAGING_MEDIA,
                                bytesProcessed = 0L,
                                totalBytes = totalMediaBytes,
                                isCancellable = true,
                            ),
                        )
                    }
                },
                onAttachmentStream = { meta, attStream ->
                    onBeforeStageAttachmentForTest?.invoke(meta)
                    val store = mediaStore ?: throw BackupException.MissingMedia()
                    val writtenSha = store.writeStagedMediaFromStream(
                        uuid = meta.uuid,
                        input = attStream,
                        plaintextLength = meta.byteSize,
                        onBytesWritten = { delta ->
                            ctx.ensureActive()
                            stagedBytes += delta.toLong()
                            onProgress(
                                BackupProgress(
                                    stage = BackupStage.STAGING_MEDIA,
                                    bytesProcessed = stagedBytes.coerceAtMost(totalMediaBytes),
                                    totalBytes = totalMediaBytes,
                                    isCancellable = true,
                                ),
                            )
                        },
                    )
                    if (!writtenSha.equals(meta.sha256, ignoreCase = true)) {
                        throw BackupException.CorruptFile()
                    }
                },
                onProfilePictureStream = { picMeta, picStream ->
                    val picStore = profilePictureStore ?: return@readAndValidate
                    val writtenSha = picStore.writeStagedFromStream(
                        input = picStream,
                        plaintextLength = picMeta.byteSize,
                    )
                    if (!writtenSha.equals(picMeta.sha256, ignoreCase = true)) {
                        throw BackupException.CorruptFile()
                    }
                },
                checkCancelled = { ctx.ensureActive() },
            )
        }
    }

    private suspend fun dryRunStream(
        rawInput: InputStream,
        passphrase: CharArray,
        onProgress: (BackupProgress) -> Unit,
    ): BackupDryRunResult {
        val ctx = kotlin.coroutines.coroutineContext
        onProgress(BackupProgress(BackupStage.PREPARING_KEY, isCancellable = true))
        var totalMediaBytes = 0L
        var readBytes = 0L
        val parsed = rawInput.use { stream ->
            val buffered = BufferedInputStream(stream, STREAM_BUFFER_SIZE)
            val gcmIn = crypto.openDecryptingStream(buffered, passphrase) {
                ctx.ensureActive()
                onProgress(BackupProgress(BackupStage.VERIFYING_BACKUP, isCancellable = true))
            }
            BackupArchive.readAndValidate(
                input = gcmIn,
                maxSchemaVersion = JournalDatabase.VERSION,
                expectAttachmentFiles = true,
                onManifestParsed = { manifest ->
                    totalMediaBytes = manifest.totalAttachmentBytes
                    onProgress(
                        BackupProgress(
                            stage = BackupStage.VERIFYING_BACKUP,
                            bytesProcessed = 0L,
                            totalBytes = totalMediaBytes,
                            isCancellable = true,
                        ),
                    )
                },
                onAttachmentStream = null,
                onBytesRead = { delta ->
                    readBytes += delta.toLong()
                    onProgress(
                        BackupProgress(
                            stage = BackupStage.VERIFYING_BACKUP,
                            bytesProcessed = readBytes.coerceAtMost(totalMediaBytes),
                            totalBytes = totalMediaBytes,
                            isCancellable = true,
                        ),
                    )
                },
                checkCancelled = { ctx.ensureActive() },
            )
        }
        return BackupDryRunResult(
            entryCount = parsed.preview.entryCount,
            tagCount = parsed.preview.tagCount,
            attachmentCount = parsed.preview.attachmentCount,
            totalAttachmentBytes = parsed.preview.totalAttachmentBytes,
            earliestDate = parsed.preview.earliestDate,
            latestDate = parsed.preview.latestDate,
            createdAt = parsed.preview.createdAt,
            formatVersion = parsed.manifest.formatVersion,
        )
    }

    private fun verifyWrittenBackup(
        rawInput: InputStream,
        passphrase: CharArray,
        expected: BackupManifest,
        onBytesRead: (Long) -> Unit,
        checkCancelled: () -> Unit,
    ) {
        var readBytes = 0L
        val verified = rawInput.use { stream ->
            val buffered = BufferedInputStream(stream, STREAM_BUFFER_SIZE)
            val gcmIn = crypto.openDecryptingStream(buffered, passphrase)
            BackupArchive.readAndValidate(
                input = gcmIn,
                maxSchemaVersion = JournalDatabase.VERSION,
                expectAttachmentFiles = true,
                onBytesRead = { delta ->
                    readBytes += delta.toLong()
                    onBytesRead(readBytes)
                },
                checkCancelled = checkCancelled,
            )
        }
        val actual = verified.manifest
        if (actual.formatVersion != expected.formatVersion ||
            actual.schemaVersion != expected.schemaVersion ||
            actual.entryCount != expected.entryCount ||
            actual.tagCount != expected.tagCount ||
            actual.attachmentCount != expected.attachmentCount ||
            actual.templateCount != expected.templateCount ||
            actual.totalAttachmentBytes != expected.totalAttachmentBytes ||
            actual.createdAt != expected.createdAt ||
            actual.profilePicture != expected.profilePicture
        ) {
            throw BackupException.CorruptFile()
        }
    }

    private suspend fun applyRestoredDataPreferences(
        data: BackupData,
        applyTheme: Boolean,
        applySettings: Boolean,
    ) {
        val theme = if (applyTheme) data.theme else null
        val restored = if (applySettings) data.settings else null
        if (theme == null && restored == null) return
        settingsRepository.applyRestoredPreferences(
            themeMode = theme?.let { ThemeMode.fromStorage(it.themeMode) },
            dynamicColor = theme?.dynamicColor,
            weekStart = restored?.weekStart?.let { WeekStart.fromStorage(it) },
            showPromptOfTheDay = restored?.showPromptOfTheDay,
            showOnThisDay = restored?.showOnThisDay,
            showStreaks = restored?.showStreaks,
            writingReminderEnabled = restored?.writingReminderEnabled,
            writingReminderHour = restored?.writingReminderHour,
            writingReminderMinute = restored?.writingReminderMinute,
            writingReminderDays = restored?.writingReminderDays?.toSet(),
            backupReminderEnabled = restored?.backupReminderEnabled,
            letterNotificationHour = restored?.letterNotificationHour,
            letterNotificationMinute = restored?.letterNotificationMinute,
            patternsEnabled = restored?.patternsEnabled,
            hiddenPatternTypes = restored?.hiddenPatternTypes?.mapNotNull {
                com.ayomidade.journal.android.patterns.PatternType.fromStorage(it)
            }?.toSet(),
            weeklyReviewEnabled = restored?.weeklyReviewEnabled,
            weeklyReviewNotificationEnabled = restored?.weeklyReviewNotificationEnabled,
            weeklyReviewNotificationHour = restored?.weeklyReviewNotificationHour,
            weeklyReviewNotificationMinute = restored?.weeklyReviewNotificationMinute,
            showNotificationPortrait = restored?.showNotificationPortrait,
            hasSeenTour = restored?.hasSeenTour,
            hasSeenTourUpdateCard = restored?.hasSeenTourUpdateCard,
        )
    }

    private suspend fun snapshotJournal(): Pair<BackupManifest, BackupData> {
        val settings = settingsRepository.settings.first()
        val snapshot = database.withTransaction {
            JournalSnapshot(
                entries = entryDao.getAllEntriesOnce(),
                tags = entryDao.getAllTagsOnce(),
                crossRefs = entryDao.getAllCrossRefsOnce(),
                attachments = attachmentDao.getAllActiveForEntriesOnce(),
                templates = templateDao.getAllOnce(),
            )
        }
        val entryUuidById = HashMap<Long, String>(snapshot.entries.size * 2)
        val backupEntries = snapshot.entries.map { e ->
            entryUuidById[e.id] = e.uuid
            val isUnopened = LetterStatusEvaluator.isUnopenedLetter(e.kind, e.openedAt)
            BackupEntry(
                uuid = e.uuid,
                title = e.title,
                body = e.body,
                mood = e.mood,
                entryDate = e.entryDate,
                createdAt = e.createdAt,
                updatedAt = e.updatedAt,
                pinnedAt = if (e.hidden || isUnopened) null else e.pinnedAt,
                hidden = if (isUnopened) false else e.hidden,
                kind = e.kind,
                sealedUntil = e.sealedUntil,
                sealedAt = e.sealedAt,
                openedAt = e.openedAt,
                openedEarly = e.openedEarly,
                label = e.label,
                moodNow = e.moodNow,
            )
        }
        val tagUuidById = HashMap<Long, String>(snapshot.tags.size * 2)
        val backupTags = snapshot.tags.map { t ->
            tagUuidById[t.id] = t.uuid
            BackupTag(uuid = t.uuid, name = t.name)
        }
        val backupLinks = snapshot.crossRefs.mapNotNull { ref ->
            val entryUuid = entryUuidById[ref.entryId] ?: return@mapNotNull null
            val tagUuid = tagUuidById[ref.tagId] ?: return@mapNotNull null
            BackupEntryTag(entryUuid = entryUuid, tagUuid = tagUuid)
        }
        val backupAttachments = snapshot.attachments.mapNotNull { att ->
            val entryId = att.entryId ?: return@mapNotNull null
            val entryUuid = entryUuidById[entryId] ?: return@mapNotNull null
            BackupAttachment(
                uuid = att.uuid,
                entryUuid = entryUuid,
                type = att.type,
                mimeType = att.mimeType,
                byteSize = att.byteSize,
                durationMs = att.durationMs,
                width = att.width,
                height = att.height,
                sha256 = att.sha256.lowercase(Locale.ROOT),
                createdAt = att.createdAt,
            )
        }
        val backupTemplates = snapshot.templates.map { t ->
            BackupTemplate(
                uuid = t.uuid,
                name = t.name,
                body = t.body,
                createdAt = t.createdAt,
                updatedAt = t.updatedAt,
                sortOrder = t.sortOrder,
            )
        }
        val totalAttBytes = backupAttachments.sumOf { it.byteSize }
        val profilePictureMeta = profilePictureStore?.readMetadataOrNull(
            updatedAtHint = settings.profilePictureUpdatedAt,
        )?.let { meta ->
            BackupProfilePicture(
                mimeType = meta.mimeType,
                byteSize = meta.byteSize,
                sha256 = meta.sha256,
                updatedAt = meta.updatedAt,
            )
        }
        val now = clockMillis()
        val manifest = BackupManifest(
            formatVersion = BackupCrypto.CURRENT_FORMAT_VERSION,
            appVersion = appVersion,
            schemaVersion = JournalDatabase.VERSION,
            createdAt = now,
            entryCount = backupEntries.size,
            tagCount = backupTags.size,
            attachmentCount = backupAttachments.size,
            totalAttachmentBytes = totalAttBytes,
            attachments = backupAttachments,
            templateCount = backupTemplates.size,
            profilePicture = profilePictureMeta,
        )
        // Intentionally excludes main and vault PIN hashes, salts, lockouts, Keystore keys,
        // DB/media keys, security settings, notification permission state, and local cache fields.
        val data = BackupData(
            entries = backupEntries,
            tags = backupTags,
            entryTags = backupLinks,
            theme = BackupTheme(
                themeMode = settings.themeMode.storageValue,
                dynamicColor = settings.dynamicColor,
            ),
            templates = backupTemplates,
            settings = BackupSettings(
                weekStart = settings.weekStart.storageValue,
                showPromptOfTheDay = settings.showPromptOfTheDay,
                showOnThisDay = settings.showOnThisDay,
                showStreaks = settings.showStreaks,
                writingReminderEnabled = settings.writingReminderEnabled,
                writingReminderHour = settings.writingReminderHour,
                writingReminderMinute = settings.writingReminderMinute,
                writingReminderDays = settings.writingReminderDays.sorted(),
                backupReminderEnabled = settings.backupReminderEnabled,
                letterNotificationHour = settings.letterNotificationHour,
                letterNotificationMinute = settings.letterNotificationMinute,
                patternsEnabled = settings.patternsEnabled,
                hiddenPatternTypes = settings.hiddenPatternTypes.map { it.storageKey }.sorted(),
                weeklyReviewEnabled = settings.weeklyReviewEnabled,
                weeklyReviewNotificationEnabled = settings.weeklyReviewNotificationEnabled,
                weeklyReviewNotificationHour = settings.weeklyReviewNotificationHour,
                weeklyReviewNotificationMinute = settings.weeklyReviewNotificationMinute,
                showNotificationPortrait = settings.showNotificationPortrait,
                hasSeenTour = settings.hasSeenTour,
                hasSeenTourUpdateCard = settings.hasSeenTourUpdateCard,
            ),
        )
        return manifest to data
    }

    private data class JournalSnapshot(
        val entries: List<com.ayomidade.journal.android.data.local.EntryEntity>,
        val tags: List<com.ayomidade.journal.android.data.local.TagEntity>,
        val crossRefs: List<com.ayomidade.journal.android.data.local.EntryTagCrossRef>,
        val attachments: List<com.ayomidade.journal.android.data.local.AttachmentEntity>,
        val templates: List<com.ayomidade.journal.android.data.local.TemplateEntity>,
    )

    private fun openTruncatedOutputStream(uri: Uri): OutputStream {
        return try {
            appContext.contentResolver.openOutputStream(uri, "wt")
        } catch (_: IllegalArgumentException) {
            appContext.contentResolver.openOutputStream(uri, "w")
        } ?: throw BackupException.IoError()
    }

    private fun shareCacheDir(): File = File(appContext.cacheDir, SHARE_CACHE_DIR)

    companion object {
        const val FILE_EXTENSION = "journalbackup"
        const val MIME_TYPE = "application/octet-stream"
        const val DEFAULT_CLOUD_FILE_NAME = "velora-journal.$FILE_EXTENSION"
        private const val SHARE_CACHE_DIR = "backup_share"
        private const val STREAM_BUFFER_SIZE = 65_536
        private val TIMESTAMP_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss", Locale.US).withZone(ZoneOffset.UTC)

        fun suggestedBackupFileName(date: CalendarDate): String =
            "journal-backup-${date.toIsoString()}.$FILE_EXTENSION"

        fun timestampedBackupFileName(epochMillis: Long, collisionIndex: Int = 0): String {
            val stamp = TIMESTAMP_FORMATTER.format(Instant.ofEpochMilli(epochMillis))
            return if (collisionIndex <= 0) {
                "journal-backup-$stamp.$FILE_EXTENSION"
            } else {
                "journal-backup-$stamp-${collisionIndex + 1}.$FILE_EXTENSION"
            }
        }
    }
}
