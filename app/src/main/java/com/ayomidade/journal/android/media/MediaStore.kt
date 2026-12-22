package com.ayomidade.journal.android.media

import android.content.Context
import android.os.StatFs
import java.io.File
import java.io.InputStream
import java.util.UUID

/**
 * Manages app-private encrypted media directories, atomic restore/undo swaps,
 * and short-lived plaintext temp files for the system camera and audio recorder.
 */
class MediaStore(
    private val context: Context,
    private val keyManager: MediaKeyManager,
    private val chunkSize: Int = MediaLimits.DEFAULT_CHUNK_SIZE,
    private val freeSpaceProvider: (() -> Long)? = null,
) {
    private val noBackupRoot: File get() = context.noBackupFilesDir
    private val cacheRoot: File get() = context.cacheDir

    val mediaDir: File get() = File(noBackupRoot, DIR_MEDIA)
    val thumbDir: File get() = File(noBackupRoot, DIR_THUMBS)
    val stagingDir: File get() = File(noBackupRoot, DIR_STAGING)
    val snapshotMediaDir: File get() = File(noBackupRoot, DIR_SNAPSHOT_MEDIA)
    val snapshotThumbsDir: File get() = File(noBackupRoot, DIR_SNAPSHOT_THUMBS)
    private val pendingSnapshotMediaDir: File get() = File(noBackupRoot, DIR_PENDING_SNAPSHOT_MEDIA)
    private val pendingSnapshotThumbsDir: File get() = File(noBackupRoot, DIR_PENDING_SNAPSHOT_THUMBS)
    private val undoTrashMediaDir: File get() = File(noBackupRoot, DIR_UNDO_TRASH_MEDIA)
    private val undoTrashThumbsDir: File get() = File(noBackupRoot, DIR_UNDO_TRASH_THUMBS)
    private val cameraTempDir: File get() = File(cacheRoot, DIR_CAMERA_TEMP)
    private val audioTempDir: File get() = File(cacheRoot, DIR_AUDIO_TEMP)
    val audioSegmentStore: AudioSegmentStore by lazy {
        AudioSegmentStore(File(audioTempDir, AudioSegmentStore.DIR_SESSIONS))
    }

    fun mediaFile(uuid: String): File = resolveUuidFile(mediaDir, uuid)

    fun thumbFile(uuid: String): File = resolveUuidFile(thumbDir, uuid)

    fun stagedFile(uuid: String): File = resolveUuidFile(stagingDir, uuid)

    fun mediaFileExists(uuid: String): Boolean {
        val file = runCatching { mediaFile(uuid) }.getOrNull() ?: return false
        return file.exists() && file.isFile
    }

    fun thumbFileExists(uuid: String): Boolean {
        val file = runCatching { thumbFile(uuid) }.getOrNull() ?: return false
        return file.exists() && file.isFile
    }

    fun stagedFileExists(uuid: String): Boolean {
        val file = runCatching { stagedFile(uuid) }.getOrNull() ?: return false
        return file.exists() && file.isFile
    }

    fun writeMediaFromStream(
        uuid: String,
        input: InputStream,
        plaintextLength: Long,
        onBytesWritten: (Int) -> Unit = {},
    ): String {
        val target = mediaFile(uuid)
        return keyManager.withKey { key ->
            EncryptedMediaFile.writeFromStream(
                targetFile = target,
                input = input,
                plaintextLength = plaintextLength,
                key = key,
                bindingId = EncryptedMediaFile.mediaBindingId(uuid),
                chunkSize = chunkSize,
                onBytesWritten = onBytesWritten,
            )
        }
    }

    fun writeMediaBytes(uuid: String, plaintext: ByteArray): String {
        val target = mediaFile(uuid)
        return keyManager.withKey { key ->
            EncryptedMediaFile.writeBytes(
                targetFile = target,
                plaintext = plaintext,
                key = key,
                bindingId = EncryptedMediaFile.mediaBindingId(uuid),
                chunkSize = chunkSize,
            )
        }
    }

    fun writeThumbnailBytes(uuid: String, plaintext: ByteArray): String {
        val target = thumbFile(uuid)
        return keyManager.withKey { key ->
            EncryptedMediaFile.writeBytes(
                targetFile = target,
                plaintext = plaintext,
                key = key,
                bindingId = EncryptedMediaFile.thumbnailBindingId(uuid),
                chunkSize = chunkSize,
            )
        }
    }

    fun writeStagedMediaFromStream(
        uuid: String,
        input: InputStream,
        plaintextLength: Long,
        onBytesWritten: (Int) -> Unit = {},
    ): String {
        val target = stagedFile(uuid)
        return keyManager.withKey { key ->
            EncryptedMediaFile.writeFromStream(
                targetFile = target,
                input = input,
                plaintextLength = plaintextLength,
                key = key,
                bindingId = EncryptedMediaFile.mediaBindingId(uuid),
                chunkSize = chunkSize,
                onBytesWritten = onBytesWritten,
            )
        }
    }

    fun openMediaReader(uuid: String): EncryptedMediaReader {
        val target = mediaFile(uuid)
        return keyManager.withKey { key ->
            EncryptedMediaReader(target, key, EncryptedMediaFile.mediaBindingId(uuid))
        }
    }

    fun openMediaInputStream(uuid: String): InputStream {
        return openMediaReader(uuid).openInputStream(closeReaderOnClose = true)
    }

    fun openThumbnailReader(uuid: String): EncryptedMediaReader {
        val target = thumbFile(uuid)
        return keyManager.withKey { key ->
            EncryptedMediaReader(target, key, EncryptedMediaFile.thumbnailBindingId(uuid))
        }
    }

    fun openMediaDataSource(uuid: String): EncryptedMediaDataSource {
        return EncryptedMediaDataSource(openMediaReader(uuid))
    }

    fun deleteMediaAndThumb(uuid: String) {
        val media = runCatching { mediaFile(uuid) }.getOrNull()
        val thumb = runCatching { thumbFile(uuid) }.getOrNull()
        if (media != null) EncryptedMediaFile.overwriteAndDelete(media)
        if (thumb != null) EncryptedMediaFile.overwriteAndDelete(thumb)
    }

    fun listMediaFileNames(): List<String> =
        mediaDir.takeIf { it.isDirectory }
            ?.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".tmp") }
            ?.map { it.name }
            ?: emptyList()

    fun listThumbFileNames(): List<String> =
        thumbDir.takeIf { it.isDirectory }
            ?.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".tmp") }
            ?.map { it.name }
            ?: emptyList()

    fun deleteOrphanFile(isThumb: Boolean, fileName: String) {
        val parent = if (isThumb) thumbDir else mediaDir
        if (!parent.isDirectory) return
        val candidate = File(parent, fileName)
        if (!isChildOf(parent, candidate)) return
        EncryptedMediaFile.overwriteAndDelete(candidate)
    }

    fun clearStaging() {
        deleteDirectoryContents(stagingDir, overwrite = false)
    }

    /**
     * Moves existing media/thumbs into pending snapshot dirs and moves staged restore files into
     * mediaDir. Call [commitReplaceMediaSwap] on success or [rollbackReplaceMediaSwap] on failure.
     */
    fun beginReplaceMediaSwap(expectedStagedUuids: Set<String>) {
        deleteRecursively(pendingSnapshotMediaDir)
        deleteRecursively(pendingSnapshotThumbsDir)
        for (uuid in expectedStagedUuids) {
            if (!stagedFileExists(uuid)) {
                throw MediaException.MissingFile("Staged media missing for restore")
            }
        }

        val movedOldMedia = if (mediaDir.exists()) {
            if (!mediaDir.renameTo(pendingSnapshotMediaDir)) {
                throw MediaException.IoError("Could not move existing media aside for restore")
            }
            true
        } else {
            pendingSnapshotMediaDir.mkdirs()
            false
        }

        val movedOldThumbs = if (thumbDir.exists()) {
            if (!thumbDir.renameTo(pendingSnapshotThumbsDir)) {
                if (movedOldMedia) pendingSnapshotMediaDir.renameTo(mediaDir)
                throw MediaException.IoError("Could not move existing thumbnails aside for restore")
            }
            true
        } else {
            pendingSnapshotThumbsDir.mkdirs()
            false
        }

        val movedStaged = mutableListOf<String>()
        try {
            if (!mediaDir.mkdirs() && !mediaDir.isDirectory) {
                throw MediaException.IoError("Could not create media directory")
            }
            thumbDir.mkdirs()
            for (uuid in expectedStagedUuids) {
                val src = stagedFile(uuid)
                val dst = mediaFile(uuid)
                if (!src.renameTo(dst)) {
                    throw MediaException.IoError("Could not move staged media into place")
                }
                movedStaged.add(uuid)
            }
        } catch (e: Exception) {
            // Move staged files back and restore prior directories.
            for (uuid in movedStaged) {
                runCatching { mediaFile(uuid).renameTo(stagedFile(uuid)) }
            }
            deleteRecursively(mediaDir)
            deleteRecursively(thumbDir)
            if (movedOldMedia || pendingSnapshotMediaDir.exists()) {
                pendingSnapshotMediaDir.renameTo(mediaDir)
            }
            if (movedOldThumbs || pendingSnapshotThumbsDir.exists()) {
                pendingSnapshotThumbsDir.renameTo(thumbDir)
            }
            throw e
        }
    }

    fun rollbackReplaceMediaSwap() {
        stagingDir.mkdirs()
        mediaDir.takeIf { it.isDirectory }?.listFiles()?.forEach { file ->
            if (file.isFile) {
                runCatching { file.renameTo(File(stagingDir, file.name)) }
            }
        }
        deleteRecursively(mediaDir)
        deleteRecursively(thumbDir)
        if (pendingSnapshotMediaDir.exists()) {
            pendingSnapshotMediaDir.renameTo(mediaDir)
        }
        if (pendingSnapshotThumbsDir.exists()) {
            pendingSnapshotThumbsDir.renameTo(thumbDir)
        }
    }

    fun commitReplaceMediaSwap() {
        deleteRecursively(snapshotMediaDir)
        deleteRecursively(snapshotThumbsDir)
        if (pendingSnapshotMediaDir.exists()) {
            pendingSnapshotMediaDir.renameTo(snapshotMediaDir)
        }
        if (pendingSnapshotThumbsDir.exists()) {
            pendingSnapshotThumbsDir.renameTo(snapshotThumbsDir)
        }
        clearStaging()
    }

    /** Moves only non-existing staged files into mediaDir for Merge mode. Returns moved UUIDs. */
    fun moveStagedMediaForMerge(uuids: Collection<String>): List<String> {
        mediaDir.mkdirs()
        val moved = mutableListOf<String>()
        try {
            for (uuid in uuids) {
                val dst = mediaFile(uuid)
                if (dst.exists()) continue
                val src = stagedFile(uuid)
                if (!src.exists()) {
                    throw MediaException.MissingFile("Staged media missing for merge")
                }
                if (!src.renameTo(dst)) {
                    throw MediaException.IoError("Could not move staged media for merge")
                }
                moved.add(uuid)
            }
            return moved
        } catch (e: Exception) {
            rollbackMergedMedia(moved)
            throw e
        }
    }

    fun rollbackMergedMedia(movedUuids: Collection<String>) {
        stagingDir.mkdirs()
        for (uuid in movedUuids) {
            val current = runCatching { mediaFile(uuid) }.getOrNull() ?: continue
            val staged = runCatching { stagedFile(uuid) }.getOrNull() ?: continue
            if (current.exists() && !current.renameTo(staged)) {
                EncryptedMediaFile.overwriteAndDelete(current)
            }
        }
    }

    fun beginUndoMediaSwap() {
        deleteRecursively(undoTrashMediaDir)
        deleteRecursively(undoTrashThumbsDir)
        if (mediaDir.exists() && !mediaDir.renameTo(undoTrashMediaDir)) {
            throw MediaException.IoError("Could not move current media aside for undo")
        }
        if (thumbDir.exists() && !thumbDir.renameTo(undoTrashThumbsDir)) {
            if (undoTrashMediaDir.exists()) undoTrashMediaDir.renameTo(mediaDir)
            throw MediaException.IoError("Could not move current thumbnails aside for undo")
        }
        if (snapshotMediaDir.exists()) {
            if (!snapshotMediaDir.renameTo(mediaDir)) {
                if (undoTrashMediaDir.exists()) undoTrashMediaDir.renameTo(mediaDir)
                if (undoTrashThumbsDir.exists()) undoTrashThumbsDir.renameTo(thumbDir)
                throw MediaException.IoError("Could not restore safety snapshot media")
            }
        } else {
            mediaDir.mkdirs()
        }
        if (snapshotThumbsDir.exists()) {
            if (!snapshotThumbsDir.renameTo(thumbDir)) {
                thumbDir.mkdirs()
            }
        } else {
            thumbDir.mkdirs()
        }
    }

    fun rollbackUndoMediaSwap() {
        if (mediaDir.exists()) {
            deleteRecursively(snapshotMediaDir)
            mediaDir.renameTo(snapshotMediaDir)
        }
        if (thumbDir.exists()) {
            deleteRecursively(snapshotThumbsDir)
            thumbDir.renameTo(snapshotThumbsDir)
        }
        if (undoTrashMediaDir.exists()) {
            undoTrashMediaDir.renameTo(mediaDir)
        }
        if (undoTrashThumbsDir.exists()) {
            undoTrashThumbsDir.renameTo(thumbDir)
        }
    }

    fun commitUndoMediaSwap() {
        deleteRecursively(undoTrashMediaDir)
        deleteRecursively(undoTrashThumbsDir)
        deleteRecursively(snapshotMediaDir)
        deleteRecursively(snapshotThumbsDir)
    }

    fun deleteSafetySnapshotMedia() {
        deleteRecursively(snapshotMediaDir)
        deleteRecursively(snapshotThumbsDir)
        deleteRecursively(pendingSnapshotMediaDir)
        deleteRecursively(pendingSnapshotThumbsDir)
    }

    fun totalStoredEncryptedBytes(): Long {
        val mediaBytes = mediaDir.takeIf { it.isDirectory }
            ?.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }?.sumOf { it.length() } ?: 0L
        val thumbBytes = thumbDir.takeIf { it.isDirectory }
            ?.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }?.sumOf { it.length() } ?: 0L
        return mediaBytes + thumbBytes
    }

    fun getFreeSpaceBytes(): Long {
        freeSpaceProvider?.let { return it() }
        return runCatching {
            noBackupRoot.mkdirs()
            StatFs(noBackupRoot.absolutePath).availableBytes
        }.getOrElse { noBackupRoot.usableSpace }
    }

    fun getCacheFreeSpaceBytes(): Long {
        freeSpaceProvider?.let { return it() }
        return runCatching {
            cacheRoot.mkdirs()
            StatFs(cacheRoot.absolutePath).availableBytes
        }.getOrElse { cacheRoot.usableSpace }
    }

    fun createCameraTempFile(): File {
        cameraTempDir.mkdirs()
        return File(cameraTempDir, "${UUID.randomUUID()}.jpg")
    }

    fun createAudioTempFile(): File {
        audioTempDir.mkdirs()
        return File(audioTempDir, "${UUID.randomUUID()}.m4a")
    }

    fun getExportTempDir(): File = File(cacheRoot, DIR_EXPORT_TEMP).apply { mkdirs() }

    fun clearExportTemp() {
        val dir = File(cacheRoot, DIR_EXPORT_TEMP)
        if (dir.isDirectory) {
            deleteDirectoryContents(dir, overwrite = true)
        }
    }

    fun overwriteAndDelete(file: File) {
        EncryptedMediaFile.overwriteAndDelete(file)
    }

    fun clearCachedKey() {
        keyManager.clearCachedKey()
    }

    private fun resolveUuidFile(dir: File, uuid: String): File {
        requireValidUuid(uuid)
        val file = File(dir, uuid)
        require(isChildOf(dir, file)) { "Resolved media path escaped target directory" }
        return file
    }

    companion object {
        const val DIR_MEDIA = "media"
        const val DIR_THUMBS = "media_thumbs"
        const val DIR_STAGING = "media_restore_staging"
        const val DIR_SNAPSHOT_MEDIA = "safety_snapshot_media"
        const val DIR_SNAPSHOT_THUMBS = "safety_snapshot_thumbs"
        private const val DIR_PENDING_SNAPSHOT_MEDIA = "safety_snapshot_media_pending"
        private const val DIR_PENDING_SNAPSHOT_THUMBS = "safety_snapshot_thumbs_pending"
        private const val DIR_UNDO_TRASH_MEDIA = "media_undo_trash"
        private const val DIR_UNDO_TRASH_THUMBS = "thumbs_undo_trash"
        const val DIR_CAMERA_TEMP = "camera_temp"
        const val DIR_AUDIO_TEMP = "audio_temp"
        const val DIR_EXPORT_TEMP = "export_temp"
        const val DIR_BACKUP_STAGING = "backup_staging"

        private val UUID_REGEX =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

        fun isValidUuid(value: String): Boolean = UUID_REGEX.matches(value)

        fun requireValidUuid(value: String) {
            require(isValidUuid(value)) { "Invalid attachment UUID" }
        }

        /**
         * Removes leftover plaintext temp files and incomplete staging/swap files on startup
         * without opening the database or touching the Android Keystore.
         */
        fun cleanupStaleTempFilesStatic(context: Context) {
            deleteDirectoryContents(File(context.cacheDir, DIR_CAMERA_TEMP), overwrite = true)
            // Preserve cacheDir/audio_temp/sessions so crash recovery can offer unfinished notes after unlock.
            val audioDir = File(context.cacheDir, DIR_AUDIO_TEMP)
            if (audioDir.isDirectory) {
                audioDir.listFiles()?.forEach { child ->
                    if (child.name == AudioSegmentStore.DIR_SESSIONS) return@forEach
                    if (child.isDirectory) {
                        deleteRecursively(child)
                    } else {
                        EncryptedMediaFile.overwriteAndDelete(child)
                    }
                }
            }
            deleteDirectoryContents(File(context.cacheDir, DIR_EXPORT_TEMP), overwrite = true)
            deleteDirectoryContents(File(context.cacheDir, DIR_BACKUP_STAGING), overwrite = false)
            val noBackup = context.noBackupFilesDir
            deleteDirectoryContents(File(noBackup, DIR_STAGING), overwrite = false)
            deleteRecursively(File(noBackup, DIR_PENDING_SNAPSHOT_MEDIA))
            deleteRecursively(File(noBackup, DIR_PENDING_SNAPSHOT_THUMBS))
            deleteRecursively(File(noBackup, DIR_UNDO_TRASH_MEDIA))
            deleteRecursively(File(noBackup, DIR_UNDO_TRASH_THUMBS))
            deleteTmpFiles(File(noBackup, DIR_MEDIA))
            deleteTmpFiles(File(noBackup, DIR_THUMBS))
        }

        private fun deleteTmpFiles(dir: File) {
            if (!dir.isDirectory) return
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".tmp")) {
                    file.delete()
                }
            }
        }

        private fun deleteDirectoryContents(dir: File, overwrite: Boolean) {
            if (!dir.isDirectory) return
            dir.listFiles()?.forEach { child ->
                if (child.isDirectory) {
                    deleteRecursively(child)
                } else if (overwrite) {
                    EncryptedMediaFile.overwriteAndDelete(child)
                } else {
                    child.delete()
                }
            }
        }

        private fun deleteRecursively(file: File) {
            if (!file.exists()) return
            if (file.isDirectory) {
                file.listFiles()?.forEach { deleteRecursively(it) }
            }
            file.delete()
        }

        private fun isChildOf(parent: File, child: File): Boolean {
            return runCatching {
                val parentPath = parent.canonicalPath
                val childPath = child.canonicalPath
                childPath.startsWith(parentPath + File.separator)
            }.getOrDefault(false)
        }
    }
}
