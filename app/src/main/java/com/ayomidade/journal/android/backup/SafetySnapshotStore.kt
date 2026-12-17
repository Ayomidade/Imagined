package com.ayomidade.journal.android.backup

import android.content.Context
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.security.KeystoreCrypto
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.SecureRandom

fun interface SnapshotKeyWrapper {
    fun wrap(plaintext: ByteArray, aad: ByteArray): ByteArray
}

fun interface SnapshotKeyUnwrapper {
    fun unwrap(payload: ByteArray, aad: ByteArray): ByteArray
}

/**
 * Stores a single encrypted pre-replace safety snapshot in app-private noBackupFilesDir.
 * A random 32-byte AES key encrypts the chunked archive, and the key is wrapped with Android
 * Keystore AES-256-GCM. Unlike user-exported backups, safety snapshots are bound to this device.
 */
class SafetySnapshotStore(
    private val snapshotFile: File,
    private val wrapKey: SnapshotKeyWrapper,
    private val unwrapKey: SnapshotKeyUnwrapper,
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    constructor(
        context: Context,
        keystoreCrypto: KeystoreCrypto = KeystoreCrypto(KEYSTORE_ALIAS),
    ) : this(
        snapshotFile = File(context.applicationContext.noBackupFilesDir, SNAPSHOT_FILE_NAME),
        wrapKey = SnapshotKeyWrapper { plain, aad -> keystoreCrypto.encrypt(plain, aad) },
        unwrapKey = SnapshotKeyUnwrapper { payload, aad -> keystoreCrypto.decrypt(payload, aad) },
    )

    private val previousBackupFile: File
        get() = File(snapshotFile.parentFile, "$SNAPSHOT_FILE_NAME.prev")

    fun exists(): Boolean = snapshotFile.isFile && snapshotFile.length() > 0L

    /**
     * Writes a new encrypted safety snapshot atomically. Any existing snapshot is temporarily
     * retained so it can be restored if the enclosing restore transaction rolls back.
     */
    fun saveStaged(manifest: BackupManifest, data: BackupData) {
        snapshotFile.parentFile?.mkdirs()
        val tempFile = File(snapshotFile.parentFile, "$SNAPSHOT_FILE_NAME.tmp")
        val rawKey = ByteArray(BackupCrypto.KEY_BYTES).also(secureRandom::nextBytes)
        val noncePrefix = ByteArray(BackupCrypto.NONCE_PREFIX_LENGTH).also(secureRandom::nextBytes)
        try {
            val wrappedKey = wrapKey.wrap(rawKey, KEY_WRAP_AAD)
            val headerBytes = encodeHeader(wrappedKey, noncePrefix, BackupCrypto.DEFAULT_CHUNK_SIZE)
            FileOutputStream(tempFile).use { fos ->
                fos.write(headerBytes)
                val gcmOut = ChunkedGcmOutputStream(
                    underlying = fos,
                    rawKey = rawKey,
                    aadPrefix = headerBytes,
                    noncePrefix = noncePrefix,
                    chunkSize = BackupCrypto.DEFAULT_CHUNK_SIZE,
                    closeUnderlying = false,
                )
                BackupArchive.writeArchive(
                    output = gcmOut,
                    manifest = manifest,
                    data = data,
                    includeAttachmentFiles = false,
                )
                fos.fd.sync()
            }
            if (previousBackupFile.exists()) previousBackupFile.delete()
            if (snapshotFile.exists() && !snapshotFile.renameTo(previousBackupFile)) {
                snapshotFile.copyTo(previousBackupFile, overwrite = true)
            }
            if (!tempFile.renameTo(snapshotFile)) {
                tempFile.copyTo(snapshotFile, overwrite = true)
                tempFile.delete()
            }
        } catch (e: Exception) {
            tempFile.delete()
            throw BackupException.IoError(e)
        } finally {
            rawKey.fill(0)
        }
    }

    fun commitStaged() {
        if (previousBackupFile.exists()) {
            previousBackupFile.delete()
        }
    }

    fun rollbackStaged() {
        if (previousBackupFile.exists()) {
            snapshotFile.delete()
            if (!previousBackupFile.renameTo(snapshotFile)) {
                previousBackupFile.copyTo(snapshotFile, overwrite = true)
                previousBackupFile.delete()
            }
        } else {
            snapshotFile.delete()
        }
    }

    fun load(): ParsedBackup? {
        if (!exists()) return null
        var rawKey: ByteArray? = null
        try {
            snapshotFile.inputStream().buffered().use { input ->
                val recorder = ByteArrayOutputStream(256)
                val dataIn = DataInputStream(
                    object : java.io.InputStream() {
                        override fun read(): Int {
                            val b = input.read()
                            if (b >= 0) recorder.write(b)
                            return b
                        }

                        override fun read(b: ByteArray, off: Int, len: Int): Int {
                            val n = input.read(b, off, len)
                            if (n > 0) recorder.write(b, off, n)
                            return n
                        }
                    },
                )
                val magic = ByteArray(MAGIC.size)
                dataIn.readFully(magic)
                if (!magic.contentEquals(MAGIC)) throw BackupException.CorruptFile()
                val wrappedLen = dataIn.readUnsignedShort()
                if (wrappedLen !in 1..MAX_WRAPPED_KEY_LENGTH) throw BackupException.CorruptFile()
                val wrappedKey = ByteArray(wrappedLen)
                dataIn.readFully(wrappedKey)
                val noncePrefix = ByteArray(BackupCrypto.NONCE_PREFIX_LENGTH)
                dataIn.readFully(noncePrefix)
                val chunkSize = dataIn.readInt()
                if (chunkSize !in BackupCrypto.MIN_CHUNK_SIZE..BackupCrypto.MAX_CHUNK_SIZE) {
                    throw BackupException.CorruptFile()
                }
                val headerBytes = recorder.toByteArray()
                rawKey = unwrapKey.unwrap(wrappedKey, KEY_WRAP_AAD)
                val gcmIn = ChunkedGcmInputStream(
                    underlying = input,
                    rawKey = rawKey!!,
                    aadPrefix = headerBytes,
                    noncePrefix = noncePrefix,
                    chunkSize = chunkSize,
                    firstChunkAuthFailureIsWrongPassphrase = false,
                    closeUnderlying = false,
                )
                return BackupArchive.readAndValidate(
                    input = gcmIn,
                    maxSchemaVersion = JournalDatabase.VERSION,
                    expectAttachmentFiles = false,
                )
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException.CorruptFile(e)
        } finally {
            rawKey?.fill(0)
        }
    }

    fun delete() {
        snapshotFile.delete()
        previousBackupFile.delete()
    }

    private fun encodeHeader(
        wrappedKey: ByteArray,
        noncePrefix: ByteArray,
        chunkSize: Int,
    ): ByteArray {
        val baos = ByteArrayOutputStream(wrappedKey.size + 32)
        val out = DataOutputStream(baos)
        out.write(MAGIC)
        out.writeShort(wrappedKey.size)
        out.write(wrappedKey)
        out.write(noncePrefix)
        out.writeInt(chunkSize)
        out.flush()
        return baos.toByteArray()
    }

    companion object {
        private val MAGIC = "AYOMSNAP".toByteArray(Charsets.US_ASCII)
        private val KEY_WRAP_AAD = "ayomidade_safety_snapshot_v1".toByteArray(Charsets.UTF_8)
        private const val KEYSTORE_ALIAS = "ayomidade_snapshot_key_v1"
        private const val SNAPSHOT_FILE_NAME = "safety_snapshot.bin"
        private const val MAX_WRAPPED_KEY_LENGTH = 1_024
    }
}
