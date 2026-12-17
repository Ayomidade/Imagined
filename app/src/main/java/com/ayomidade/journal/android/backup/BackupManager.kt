package com.ayomidade.journal.android.backup

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import com.ayomidade.journal.android.BuildConfig
import com.ayomidade.journal.android.data.local.EntryEntity
import com.ayomidade.journal.android.data.local.EntryFtsEntity
import com.ayomidade.journal.android.data.local.EntryTagCrossRef
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.data.local.TagEntity
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.ThemeMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

/**
 * Coordinates offline encrypted backup export (with read-back verification), inspection,
 * transactional Merge/Replace restore, FTS index rebuild and verification, and Replace undo.
 */
class BackupManager(
    private val context: Context,
    private val database: JournalDatabase,
    private val settingsRepository: SettingsRepository,
    private val crypto: BackupCrypto = BackupCrypto(),
    private val safetySnapshotStore: SafetySnapshotStore = SafetySnapshotStore(context),
    private val appVersion: String = BuildConfig.VERSION_NAME,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val todayProvider: () -> CalendarDate = CalendarDate::today,
) {
    private val appContext = context.applicationContext
    private val entryDao = database.entryDao()
    private val draftDao = database.draftDao()

    fun suggestedFileName(): String = suggestedBackupFileName(todayProvider())

    fun hasSafetySnapshot(): Boolean = safetySnapshotStore.exists()

    suspend fun cleanupShareCache() = withContext(ioDispatcher) {
        val dir = shareCacheDir()
        if (dir.isDirectory) {
            dir.listFiles()?.forEach { it.delete() }
        }
    }

    suspend fun exportToUri(
        uri: Uri,
        passphrase: CharArray,
        onProgress: (BackupStage) -> Unit = {},
    ): ExportResult = withContext(ioDispatcher) {
        val writePass = passphrase.copyOf()
        val verifyPass = passphrase.copyOf()
        passphrase.fill('\u0000')
        try {
            val (manifest, data) = snapshotJournal()
            onProgress(BackupStage.PREPARING_KEY)
            val output = openTruncatedOutputStream(uri)
            output.use { rawOut ->
                BufferedOutputStream(rawOut, STREAM_BUFFER_SIZE).use { buffered ->
                    val gcmOut = crypto.openEncryptingStream(buffered, writePass) {
                        onProgress(BackupStage.WRITING_BACKUP)
                    }
                    BackupArchive.writeArchive(gcmOut, manifest, data)
                }
            }
            writePass.fill('\u0000')

            onProgress(BackupStage.VERIFYING_BACKUP)
            val readBack = appContext.contentResolver.openInputStream(uri)
                ?: throw BackupException.IoError()
            verifyWrittenBackup(readBack, verifyPass, manifest)

            settingsRepository.recordBackup(manifest.createdAt, manifest.entryCount)
            ExportResult(
                entryCount = manifest.entryCount,
                tagCount = manifest.tagCount,
                createdAt = manifest.createdAt,
            )
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw e.findBackupException() ?: BackupException.IoError(e)
        } finally {
            writePass.fill('\u0000')
            verifyPass.fill('\u0000')
        }
    }

    suspend fun exportForShare(
        passphrase: CharArray,
        onProgress: (BackupStage) -> Unit = {},
    ): Pair<Uri, ExportResult> = withContext(ioDispatcher) {
        val writePass = passphrase.copyOf()
        val verifyPass = passphrase.copyOf()
        passphrase.fill('\u0000')
        val shareDir = shareCacheDir().apply { mkdirs() }
        shareDir.listFiles()?.forEach { it.delete() }
        val targetFile = File(shareDir, suggestedFileName())
        try {
            val (manifest, data) = snapshotJournal()
            onProgress(BackupStage.PREPARING_KEY)
            FileOutputStream(targetFile).use { fos ->
                BufferedOutputStream(fos, STREAM_BUFFER_SIZE).use { buffered ->
                    val gcmOut = crypto.openEncryptingStream(buffered, writePass) {
                        onProgress(BackupStage.WRITING_BACKUP)
                    }
                    BackupArchive.writeArchive(gcmOut, manifest, data)
                }
            }
            writePass.fill('\u0000')

            onProgress(BackupStage.VERIFYING_BACKUP)
            verifyWrittenBackup(FileInputStream(targetFile), verifyPass, manifest)

            settingsRepository.recordBackup(manifest.createdAt, manifest.entryCount)
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                targetFile,
            )
            uri to ExportResult(
                entryCount = manifest.entryCount,
                tagCount = manifest.tagCount,
                createdAt = manifest.createdAt,
            )
        } catch (e: BackupException) {
            targetFile.delete()
            throw e
        } catch (e: Exception) {
            targetFile.delete()
            throw e.findBackupException() ?: BackupException.IoError(e)
        } finally {
            writePass.fill('\u0000')
            verifyPass.fill('\u0000')
        }
    }

    /** Stream-based export helper for direct tests and callers managing their own file streams. */
    suspend fun exportToFile(
        file: File,
        passphrase: CharArray,
        onProgress: (BackupStage) -> Unit = {},
    ): ExportResult = withContext(ioDispatcher) {
        val writePass = passphrase.copyOf()
        val verifyPass = passphrase.copyOf()
        passphrase.fill('\u0000')
        try {
            val (manifest, data) = snapshotJournal()
            onProgress(BackupStage.PREPARING_KEY)
            FileOutputStream(file).use { fos ->
                BufferedOutputStream(fos, STREAM_BUFFER_SIZE).use { buffered ->
                    val gcmOut = crypto.openEncryptingStream(buffered, writePass) {
                        onProgress(BackupStage.WRITING_BACKUP)
                    }
                    BackupArchive.writeArchive(gcmOut, manifest, data)
                }
            }
            writePass.fill('\u0000')

            onProgress(BackupStage.VERIFYING_BACKUP)
            verifyWrittenBackup(FileInputStream(file), verifyPass, manifest)
            settingsRepository.recordBackup(manifest.createdAt, manifest.entryCount)
            ExportResult(
                entryCount = manifest.entryCount,
                tagCount = manifest.tagCount,
                createdAt = manifest.createdAt,
            )
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw e.findBackupException() ?: BackupException.IoError(e)
        } finally {
            writePass.fill('\u0000')
            verifyPass.fill('\u0000')
        }
    }

    suspend fun inspectBackup(
        uri: Uri,
        passphrase: CharArray,
        onProgress: (BackupStage) -> Unit = {},
    ): ParsedBackup = withContext(ioDispatcher) {
        val passCopy = passphrase.copyOf()
        passphrase.fill('\u0000')
        try {
            val stream = appContext.contentResolver.openInputStream(uri)
                ?: throw BackupException.IoError()
            inspectStream(stream, passCopy, onProgress)
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw e.findBackupException() ?: BackupException.IoError(e)
        } finally {
            passCopy.fill('\u0000')
        }
    }

    suspend fun inspectFile(
        file: File,
        passphrase: CharArray,
        onProgress: (BackupStage) -> Unit = {},
    ): ParsedBackup = withContext(ioDispatcher) {
        val passCopy = passphrase.copyOf()
        passphrase.fill('\u0000')
        try {
            inspectStream(FileInputStream(file), passCopy, onProgress)
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw e.findBackupException() ?: BackupException.IoError(e)
        } finally {
            passCopy.fill('\u0000')
        }
    }

    suspend fun applyRestore(
        parsed: ParsedBackup,
        mode: RestoreMode,
        applyTheme: Boolean = (mode == RestoreMode.REPLACE),
        recordAsLastBackup: Boolean = (mode == RestoreMode.REPLACE),
        onProgress: (BackupStage) -> Unit = {},
        onBeforeCommitForTest: (suspend () -> Unit)? = null,
    ): RestoreResult = withContext(ioDispatcher) {
        var stagedSnapshot = false
        var snapshotAt = 0L
        var snapshotEntryCount = 0

        if (mode == RestoreMode.REPLACE) {
            onProgress(BackupStage.SAVING_SNAPSHOT)
            val (currentManifest, currentData) = snapshotJournal()
            snapshotAt = clockMillis()
            snapshotEntryCount = currentManifest.entryCount
            safetySnapshotStore.saveStaged(currentManifest, currentData)
            stagedSnapshot = true
        }

        onProgress(BackupStage.RESTORING)
        val result = try {
            database.withTransaction {
                val counts = when (mode) {
                    RestoreMode.REPLACE -> replaceAllInternal(parsed.data)
                    RestoreMode.MERGE -> mergeInternal(parsed.data)
                }
                rebuildAndVerifyFtsInternal()
                onBeforeCommitForTest?.invoke()
                counts
            }
        } catch (e: Throwable) {
            if (stagedSnapshot) {
                safetySnapshotStore.rollbackStaged()
            }
            throw e
        }

        if (stagedSnapshot) {
            safetySnapshotStore.commitStaged()
            settingsRepository.recordSafetySnapshot(snapshotAt, snapshotEntryCount)
        }
        if (applyTheme && parsed.data.theme != null) {
            settingsRepository.setThemeMode(ThemeMode.fromStorage(parsed.data.theme.themeMode))
            settingsRepository.setDynamicColor(parsed.data.theme.dynamicColor)
        }
        if (recordAsLastBackup) {
            settingsRepository.recordBackup(parsed.manifest.createdAt, result.totalEntries)
        }
        result
    }

    suspend fun undoLastRestore(
        onProgress: (BackupStage) -> Unit = {},
    ): RestoreResult? = withContext(ioDispatcher) {
        if (!safetySnapshotStore.exists()) {
            settingsRepository.clearSafetySnapshot()
            return@withContext null
        }
        onProgress(BackupStage.UNDOING_RESTORE)
        val snapshot = safetySnapshotStore.load() ?: run {
            settingsRepository.clearSafetySnapshot()
            return@withContext null
        }
        val result = database.withTransaction {
            val counts = replaceAllInternal(snapshot.data)
            rebuildAndVerifyFtsInternal()
            counts
        }
        snapshot.data.theme?.let { theme ->
            settingsRepository.setThemeMode(ThemeMode.fromStorage(theme.themeMode))
            settingsRepository.setDynamicColor(theme.dynamicColor)
        }
        safetySnapshotStore.delete()
        settingsRepository.clearSafetySnapshot()
        result
    }

    private suspend fun inspectStream(
        rawInput: InputStream,
        passphrase: CharArray,
        onProgress: (BackupStage) -> Unit,
    ): ParsedBackup {
        onProgress(BackupStage.PREPARING_KEY)
        return rawInput.use { stream ->
            val buffered = BufferedInputStream(stream, STREAM_BUFFER_SIZE)
            val gcmIn = crypto.openDecryptingStream(buffered, passphrase) {
                onProgress(BackupStage.READING_BACKUP)
            }
            BackupArchive.readAndValidate(gcmIn, JournalDatabase.VERSION)
        }
    }

    private fun verifyWrittenBackup(
        rawInput: InputStream,
        passphrase: CharArray,
        expected: BackupManifest,
    ) {
        val verified = rawInput.use { stream ->
            val buffered = BufferedInputStream(stream, STREAM_BUFFER_SIZE)
            val gcmIn = crypto.openDecryptingStream(buffered, passphrase)
            BackupArchive.readAndValidate(gcmIn, JournalDatabase.VERSION)
        }
        if (verified.manifest.formatVersion != expected.formatVersion ||
            verified.manifest.schemaVersion != expected.schemaVersion ||
            verified.manifest.entryCount != expected.entryCount ||
            verified.manifest.tagCount != expected.tagCount ||
            verified.manifest.attachmentCount != expected.attachmentCount ||
            verified.manifest.createdAt != expected.createdAt
        ) {
            throw BackupException.CorruptFile()
        }
    }

    private suspend fun snapshotJournal(): Pair<BackupManifest, BackupData> {
        val settings = settingsRepository.settings.first()
        val (entries, tags, crossRefs) = database.withTransaction {
            Triple(
                entryDao.getAllEntriesOnce(),
                entryDao.getAllTagsOnce(),
                entryDao.getAllCrossRefsOnce(),
            )
        }
        val entryUuidById = HashMap<Long, String>(entries.size * 2)
        val backupEntries = entries.map { e ->
            entryUuidById[e.id] = e.uuid
            BackupEntry(
                uuid = e.uuid,
                title = e.title,
                body = e.body,
                mood = e.mood,
                entryDate = e.entryDate,
                createdAt = e.createdAt,
                updatedAt = e.updatedAt,
            )
        }
        val tagUuidById = HashMap<Long, String>(tags.size * 2)
        val backupTags = tags.map { t ->
            tagUuidById[t.id] = t.uuid
            BackupTag(uuid = t.uuid, name = t.name)
        }
        val backupLinks = crossRefs.mapNotNull { ref ->
            val entryUuid = entryUuidById[ref.entryId] ?: return@mapNotNull null
            val tagUuid = tagUuidById[ref.tagId] ?: return@mapNotNull null
            BackupEntryTag(entryUuid = entryUuid, tagUuid = tagUuid)
        }
        val now = clockMillis()
        val manifest = BackupManifest(
            formatVersion = BackupCrypto.CURRENT_FORMAT_VERSION,
            appVersion = appVersion,
            schemaVersion = JournalDatabase.VERSION,
            createdAt = now,
            entryCount = backupEntries.size,
            tagCount = backupTags.size,
            attachmentCount = 0,
        )
        // Intentionally excludes PIN hash, salt, lockout, Keystore keys, DB key, and security settings.
        val data = BackupData(
            entries = backupEntries,
            tags = backupTags,
            entryTags = backupLinks,
            theme = BackupTheme(
                themeMode = settings.themeMode.storageValue,
                dynamicColor = settings.dynamicColor,
            ),
        )
        return manifest to data
    }

    private suspend fun replaceAllInternal(data: BackupData): RestoreResult {
        draftDao.deleteAll()
        entryDao.clearAllFts()
        entryDao.deleteAllCrossRefs()
        entryDao.deleteAllEntries()
        entryDao.deleteAllTags()

        val tagIdByUuid = HashMap<String, Long>(data.tags.size * 2)
        if (data.tags.isNotEmpty()) {
            val tagEntities = data.tags.map { tag ->
                val cleanName = JournalRepository.normalizeSingleTag(tag.name)!!
                TagEntity(
                    uuid = tag.uuid,
                    name = cleanName,
                    normalizedName = cleanName.lowercase(Locale.ROOT),
                )
            }
            tagEntities.chunked(BATCH_SIZE).forEachIndexed { batchIndex, batch ->
                val ids = entryDao.insertTags(batch)
                val base = batchIndex * BATCH_SIZE
                ids.forEachIndexed { i, id ->
                    tagIdByUuid[data.tags[base + i].uuid] = id
                }
            }
        }

        val entryIdByUuid = HashMap<String, Long>(data.entries.size * 2)
        if (data.entries.isNotEmpty()) {
            val entryEntities = data.entries.map { entry ->
                EntryEntity(
                    uuid = entry.uuid,
                    title = entry.title,
                    body = entry.body,
                    mood = entry.mood,
                    entryDate = entry.entryDate,
                    createdAt = entry.createdAt,
                    updatedAt = entry.updatedAt,
                )
            }
            entryEntities.chunked(BATCH_SIZE).forEachIndexed { batchIndex, batch ->
                val ids = entryDao.insertEntries(batch)
                val base = batchIndex * BATCH_SIZE
                ids.forEachIndexed { i, id ->
                    entryIdByUuid[data.entries[base + i].uuid] = id
                }
            }
        }

        if (data.entryTags.isNotEmpty()) {
            val refs = data.entryTags.map { link ->
                EntryTagCrossRef(
                    entryId = entryIdByUuid.getValue(link.entryUuid),
                    tagId = tagIdByUuid.getValue(link.tagUuid),
                )
            }
            refs.chunked(BATCH_SIZE).forEach { batch ->
                entryDao.insertCrossRefs(batch)
            }
        }

        return RestoreResult(
            mode = RestoreMode.REPLACE,
            addedCount = data.entries.size,
            updatedCount = 0,
            unchangedCount = 0,
            totalEntries = data.entries.size,
            totalTags = data.tags.size,
        )
    }

    private suspend fun mergeInternal(data: BackupData): RestoreResult {
        val existingTags = entryDao.getAllTagsOnce()
        val tagIdByUuid = HashMap<String, Long>((existingTags.size + data.tags.size) * 2)
        val tagIdByNormalized = HashMap<String, Long>((existingTags.size + data.tags.size) * 2)
        for (tag in existingTags) {
            tagIdByUuid[tag.uuid] = tag.id
            tagIdByNormalized[tag.normalizedName] = tag.id
        }

        for (backupTag in data.tags) {
            val cleanName = JournalRepository.normalizeSingleTag(backupTag.name)!!
            val normalized = cleanName.lowercase(Locale.ROOT)
            val resolvedId = tagIdByUuid[backupTag.uuid] ?: tagIdByNormalized[normalized] ?: run {
                val insertedId = entryDao.insertTag(
                    TagEntity(
                        uuid = backupTag.uuid,
                        name = cleanName,
                        normalizedName = normalized,
                    ),
                )
                if (insertedId != -1L) {
                    insertedId
                } else {
                    (entryDao.findTagByUuid(backupTag.uuid)
                        ?: entryDao.findTagByNormalizedName(normalized))!!.id
                }
            }
            tagIdByUuid[backupTag.uuid] = resolvedId
            tagIdByNormalized[normalized] = resolvedId
        }

        val tagUuidsByEntryUuid = HashMap<String, MutableList<String>>(data.entryTags.size)
        for (link in data.entryTags) {
            tagUuidsByEntryUuid.getOrPut(link.entryUuid) { mutableListOf() }.add(link.tagUuid)
        }

        val existingEntries = entryDao.getAllEntriesOnce().associateBy { it.uuid }
        var added = 0
        var updated = 0
        var unchanged = 0
        val newCrossRefs = mutableListOf<EntryTagCrossRef>()

        for (backupEntry in data.entries) {
            val existing = existingEntries[backupEntry.uuid]
            val linkedTagUuids = tagUuidsByEntryUuid[backupEntry.uuid].orEmpty()
            if (existing == null) {
                val newId = entryDao.insertEntry(
                    EntryEntity(
                        uuid = backupEntry.uuid,
                        title = backupEntry.title,
                        body = backupEntry.body,
                        mood = backupEntry.mood,
                        entryDate = backupEntry.entryDate,
                        createdAt = backupEntry.createdAt,
                        updatedAt = backupEntry.updatedAt,
                    ),
                )
                for (tagUuid in linkedTagUuids) {
                    newCrossRefs.add(EntryTagCrossRef(newId, tagIdByUuid.getValue(tagUuid)))
                }
                added++
            } else if (backupEntry.updatedAt > existing.updatedAt) {
                // Uses @Update so any child rows (such as future attachments) are never cascaded.
                entryDao.updateEntry(
                    existing.copy(
                        title = backupEntry.title,
                        body = backupEntry.body,
                        mood = backupEntry.mood,
                        entryDate = backupEntry.entryDate,
                        createdAt = backupEntry.createdAt,
                        updatedAt = backupEntry.updatedAt,
                    ),
                )
                entryDao.clearTagsForEntry(existing.id)
                for (tagUuid in linkedTagUuids) {
                    newCrossRefs.add(EntryTagCrossRef(existing.id, tagIdByUuid.getValue(tagUuid)))
                }
                updated++
            } else {
                unchanged++
            }
            if (newCrossRefs.size >= BATCH_SIZE) {
                entryDao.insertCrossRefs(newCrossRefs)
                newCrossRefs.clear()
            }
        }
        if (newCrossRefs.isNotEmpty()) {
            entryDao.insertCrossRefs(newCrossRefs)
        }

        return RestoreResult(
            mode = RestoreMode.MERGE,
            addedCount = added,
            updatedCount = updated,
            unchangedCount = unchanged,
            totalEntries = entryDao.countEntries(),
            totalTags = entryDao.getAllTagsOnce().size,
        )
    }

    private suspend fun rebuildAndVerifyFtsInternal() {
        entryDao.clearAllFts()
        val entries = entryDao.getAllEntriesOnce()
        val tagNameById = entryDao.getAllTagsOnce().associate { it.id to it.name }
        val tagNamesByEntryId = HashMap<Long, MutableList<String>>(entries.size)
        for (ref in entryDao.getAllCrossRefsOnce()) {
            val name = tagNameById[ref.tagId] ?: continue
            tagNamesByEntryId.getOrPut(ref.entryId) { mutableListOf() }.add(name)
        }
        val ftsRows = entries.map { entry ->
            EntryFtsEntity(
                rowId = entry.id,
                title = entry.title,
                body = entry.body,
                tags = tagNamesByEntryId[entry.id].orEmpty().joinToString(separator = " "),
            )
        }
        ftsRows.chunked(BATCH_SIZE).forEach { batch ->
            entryDao.upsertFtsAll(batch)
        }
        val ftsCount = entryDao.countFtsRows()
        if (ftsCount != entries.size) {
            throw IllegalStateException("FTS verification failed: expected ${entries.size}, found $ftsCount")
        }
    }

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
        private const val SHARE_CACHE_DIR = "backup_share"
        private const val STREAM_BUFFER_SIZE = 65_536
        private const val BATCH_SIZE = 500

        fun suggestedBackupFileName(date: CalendarDate): String =
            "journal-backup-${date.toIsoString()}.$FILE_EXTENSION"
    }
}
