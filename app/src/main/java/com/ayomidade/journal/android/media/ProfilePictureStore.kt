package com.ayomidade.journal.android.media

import android.content.Context
import android.graphics.Bitmap
import com.ayomidade.journal.android.media.EncryptedMediaFile.toHexLower
import com.ayomidade.journal.android.reminders.NotificationBranding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

data class ProfilePictureMeta(
    val mimeType: String,
    val byteSize: Long,
    val sha256: String,
    val updatedAt: Long,
)

/**
 * Stores the user's personal picture encrypted at rest inside app-private `noBackupFilesDir/profile/`
 * using the existing [MediaKeyManager] and 64 KB chunked AES-256-GCM format.
 *
 * Keeps no plaintext copy on disk. Caches the decoded [Bitmap] in memory only while the app is
 * unlocked; callers clear the cache on lock and background via [clearMemoryCache].
 */
class ProfilePictureStore(
    private val context: Context,
    private val keyManager: MediaKeyManager,
    private val chunkSize: Int = MediaLimits.DEFAULT_CHUNK_SIZE,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val onBrandingChanged: () -> Unit = { NotificationBranding.clearCache() },
) {
    private val profileDir: File get() = File(context.noBackupFilesDir, DIR_PROFILE)
    val pictureFile: File get() = File(profileDir, FILE_NAME)
    private val stagedFile: File get() = File(profileDir, STAGED_FILE_NAME)
    private val snapshotFile: File get() = File(profileDir, SNAPSHOT_FILE_NAME)

    private val _cachedBitmap = MutableStateFlow<Bitmap?>(null)
    val cachedBitmap: StateFlow<Bitmap?> = _cachedBitmap.asStateFlow()

    private val _hasPicture = MutableStateFlow(exists())
    val hasPicture: StateFlow<Boolean> = _hasPicture.asStateFlow()

    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    fun exists(): Boolean = pictureFile.isFile && pictureFile.length() > EncryptedMediaFile.HEADER_SIZE.toLong()

    fun hasStaged(): Boolean = stagedFile.isFile && stagedFile.length() > EncryptedMediaFile.HEADER_SIZE.toLong()

    fun hasSnapshot(): Boolean = snapshotFile.isFile && snapshotFile.length() > EncryptedMediaFile.HEADER_SIZE.toLong()

    /**
     * Encrypts and atomically saves [bytes] (already cropped 256 x 256 metadata-free image).
     * Never writes plaintext to disk. Refreshes the in-memory cache and clears notification cache.
     */
    fun save(bytes: ByteArray, updateMemoryCache: Boolean = true): ProfilePictureMeta {
        require(bytes.isNotEmpty() && bytes.size.toLong() <= ProfilePictureProcessor.MAX_ENCODED_BYTES) {
            "Profile picture bytes out of allowed range"
        }
        profileDir.mkdirs()
        val sha256 = keyManager.withKey { key ->
            EncryptedMediaFile.writeBytes(
                targetFile = pictureFile,
                plaintext = bytes,
                key = key,
                bindingId = BINDING_ID,
                chunkSize = chunkSize,
            )
        }
        val meta = ProfilePictureMeta(
            mimeType = ProcessedProfilePicture.MIME_JPEG,
            byteSize = bytes.size.toLong(),
            sha256 = sha256,
            updatedAt = clockMillis(),
        )
        _hasPicture.value = true
        if (updateMemoryCache) {
            _cachedBitmap.value = ProfilePictureProcessor.decodeStoredBitmap(bytes)
        } else {
            _cachedBitmap.value = null
        }
        _revision.value += 1L
        onBrandingChanged()
        return meta
    }

    /**
     * Reads and decrypts the stored picture bytes into memory, returning null if absent or corrupt.
     */
    fun readBytesOrNull(): ByteArray? {
        if (!exists()) return null
        return runCatching {
            keyManager.withKey { key ->
                EncryptedMediaReader(pictureFile, key, BINDING_ID).use { reader ->
                    reader.readAllBytes()
                }
            }
        }.getOrNull()
    }

    /**
     * Opens a streaming decrypting InputStream for backup export. Caller must close the stream.
     */
    fun openInputStream(): InputStream {
        return keyManager.withKey { key ->
            EncryptedMediaReader(pictureFile, key, BINDING_ID)
                .openInputStream(closeReaderOnClose = true)
        }
    }

    /**
     * Computes backup metadata for the current encrypted picture, or null if none is stored.
     */
    fun readMetadataOrNull(updatedAtHint: Long = 0L): ProfilePictureMeta? {
        val bytes = readBytesOrNull() ?: return null
        return try {
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).toHexLower()
            ProfilePictureMeta(
                mimeType = ProcessedProfilePicture.MIME_JPEG,
                byteSize = bytes.size.toLong(),
                sha256 = sha,
                updatedAt = if (updatedAtHint > 0L) updatedAtHint else pictureFile.lastModified(),
            )
        } finally {
            bytes.fill(0)
        }
    }

    /**
     * Decodes a fresh [Bitmap] from encrypted storage without touching the memory cache.
     * Useful for short-lived surfaces (notifications, lock screen while visible, shortcut creation).
     */
    fun decodeFreshBitmapOrNull(): Bitmap? {
        val bytes = readBytesOrNull() ?: return null
        return try {
            ProfilePictureProcessor.decodeStoredBitmap(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    /**
     * Loads the decrypted bitmap into the unlocked in-memory cache.
     */
    fun loadIntoMemoryCache(): Bitmap? {
        val existing = _cachedBitmap.value
        if (existing != null && !existing.isRecycled) return existing
        val decoded = decodeFreshBitmapOrNull()
        _cachedBitmap.value = decoded
        _hasPicture.value = exists()
        return decoded
    }

    /**
     * Immediately drops the decoded bitmap from the in-memory cache (called on lock and background).
     * Intentionally lets GC reclaim the bitmap after emitting null so active Compose frames never
     * draw a recycled bitmap.
     */
    fun clearMemoryCache() {
        _cachedBitmap.value = null
    }

    /**
     * Securely overwrites and deletes the encrypted profile picture, clears caches, and notifies
     * branding consumers so the default avatar is restored everywhere.
     */
    fun remove() {
        EncryptedMediaFile.overwriteAndDelete(pictureFile)
        _hasPicture.value = false
        _cachedBitmap.value = null
        _revision.value += 1L
        onBrandingChanged()
    }

    /**
     * Writes an incoming backup picture stream into the encrypted staging file and returns SHA-256.
     */
    fun writeStagedFromStream(input: InputStream, plaintextLength: Long): String {
        profileDir.mkdirs()
        return keyManager.withKey { key ->
            EncryptedMediaFile.writeFromStream(
                targetFile = stagedFile,
                input = input,
                plaintextLength = plaintextLength,
                key = key,
                bindingId = BINDING_ID,
                chunkSize = chunkSize,
            )
        }
    }

    fun writeStagedBytes(bytes: ByteArray): String {
        return writeStagedFromStream(ByteArrayInputStream(bytes), bytes.size.toLong())
    }

    fun clearStaged() {
        EncryptedMediaFile.overwriteAndDelete(stagedFile)
    }

    /**
     * Saves the current encrypted picture aside into the safety snapshot slot before Replace restore.
     */
    fun snapshotCurrentForReplace() {
        EncryptedMediaFile.overwriteAndDelete(snapshotFile)
        if (!exists()) return
        profileDir.mkdirs()
        pictureFile.copyTo(snapshotFile, overwrite = true)
    }

    /**
     * Applies the staged picture for Replace mode: replaces current if staged exists, otherwise
     * removes the current picture so Replace accurately matches the backup.
     */
    fun applyStagedForReplace(backupHasPicture: Boolean, updateMemoryCache: Boolean = true) {
        if (backupHasPicture && hasStaged()) {
            profileDir.mkdirs()
            replaceFile(stagedFile, pictureFile)
            _hasPicture.value = true
        } else {
            EncryptedMediaFile.overwriteAndDelete(pictureFile)
            clearStaged()
            _hasPicture.value = false
        }
        _cachedBitmap.value = null
        if (updateMemoryCache && _hasPicture.value) {
            loadIntoMemoryCache()
        }
        _revision.value += 1L
        onBrandingChanged()
    }

    /**
     * Applies the staged picture for Merge mode: keeps the picture already on this phone and
     * restores the backup's picture only when none is set locally.
     */
    fun applyStagedForMerge(backupHasPicture: Boolean, updateMemoryCache: Boolean = true): Boolean {
        if (exists() || !backupHasPicture || !hasStaged()) {
            clearStaged()
            return false
        }
        profileDir.mkdirs()
        replaceFile(stagedFile, pictureFile)
        _hasPicture.value = true
        _cachedBitmap.value = null
        if (updateMemoryCache) {
            loadIntoMemoryCache()
        }
        _revision.value += 1L
        onBrandingChanged()
        return true
    }

    /**
     * Restores the safety snapshot picture created before the last Replace restore.
     */
    fun restoreFromSnapshot(hadPictureBeforeReplace: Boolean, updateMemoryCache: Boolean = true) {
        if (hadPictureBeforeReplace && hasSnapshot()) {
            replaceFile(snapshotFile, pictureFile)
            _hasPicture.value = true
        } else {
            EncryptedMediaFile.overwriteAndDelete(pictureFile)
            EncryptedMediaFile.overwriteAndDelete(snapshotFile)
            _hasPicture.value = false
        }
        _cachedBitmap.value = null
        if (updateMemoryCache && _hasPicture.value) {
            loadIntoMemoryCache()
        }
        _revision.value += 1L
        onBrandingChanged()
    }

    fun deleteSnapshot() {
        EncryptedMediaFile.overwriteAndDelete(snapshotFile)
    }

    /**
     * Returns a lightweight stamp for notification icon cache keying so changes rebuild immediately.
     */
    fun cacheStamp(): String {
        val rev = _revision.value
        return if (exists()) {
            "custom:$rev:${pictureFile.lastModified()}:${pictureFile.length()}"
        } else {
            "default:$rev"
        }
    }

    private fun replaceFile(src: File, dst: File) {
        if (dst.exists() && !src.renameTo(dst)) {
            if (!dst.delete() || !src.renameTo(dst)) {
                src.copyTo(dst, overwrite = true)
                EncryptedMediaFile.overwriteAndDelete(src)
            }
        } else if (!dst.exists() && !src.renameTo(dst)) {
            src.copyTo(dst, overwrite = true)
            EncryptedMediaFile.overwriteAndDelete(src)
        }
    }

    companion object {
        const val DIR_PROFILE = "profile"
        const val FILE_NAME = "profile_picture.enc"
        private const val STAGED_FILE_NAME = "profile_picture.enc.staged"
        private const val SNAPSHOT_FILE_NAME = "profile_picture.enc.snap"
        const val BINDING_ID = "profile_picture:current"

        /**
         * Returns the encrypted profile picture file path for read-only consumers such as
         * background notification builders.
         */
        fun encryptedFile(context: Context): File =
            File(File(context.applicationContext.noBackupFilesDir, DIR_PROFILE), FILE_NAME)
    }
}
