package com.ayomidade.journal.android.security

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.security.KeyStore

/**
 * Opt-in store for a remembered backup passphrase used only by scheduled automatic backups.
 * The passphrase is encrypted with a dedicated non-exportable Android Keystore AES-256-GCM key
 * and saved under noBackupFilesDir so it is excluded from device backups, journal backups, and
 * exports. Disabled by default and removable at any time.
 */
class BackupPassphraseStore(
    private val storageFile: File,
    private val crypto: KeystoreCrypto = KeystoreCrypto(KEY_ALIAS),
    private val deleteKeystoreKey: () -> Unit = { deleteKeyIfPresent(KEY_ALIAS) },
) {
    constructor(context: Context) : this(
        storageFile = File(context.applicationContext.noBackupFilesDir, FILE_NAME),
    )

    private val lock = Any()
    private val _hasSavedPassphrase = MutableStateFlow(storageFile.isFile && storageFile.length() > 0L)
    val hasSavedPassphrase: StateFlow<Boolean> = _hasSavedPassphrase.asStateFlow()

    fun hasPassphrase(): Boolean = synchronized(lock) {
        val exists = storageFile.isFile && storageFile.length() > 0L
        _hasSavedPassphrase.value = exists
        exists
    }

    /**
     * Encrypts and stores [passphrase], clearing the caller's array when finished.
     */
    fun savePassphrase(passphrase: CharArray) {
        val encoded = encodeUtf8(passphrase)
        passphrase.fill('\u0000')
        try {
            require(encoded.isNotEmpty()) { "Backup passphrase cannot be empty" }
            val wrapped = crypto.encrypt(encoded, ASSOCIATED_DATA)
            synchronized(lock) {
                KeystoreCrypto.writeAtomically(storageFile, wrapped)
                _hasSavedPassphrase.value = true
            }
        } finally {
            encoded.fill(0)
        }
    }

    /**
     * Decrypts and returns the remembered passphrase, or null if absent or unreadable.
     * Callers must zeroize the returned CharArray immediately after use.
     */
    fun loadPassphrase(): CharArray? {
        val payload = synchronized(lock) {
            if (!storageFile.isFile || storageFile.length() <= 0L) {
                _hasSavedPassphrase.value = false
                return null
            }
            runCatching { storageFile.readBytes() }.getOrNull() ?: return null
        }
        val plaintext = try {
            crypto.decrypt(payload, ASSOCIATED_DATA)
        } catch (_: Exception) {
            return null
        } finally {
            payload.fill(0)
        }
        return try {
            decodeUtf8(plaintext)
        } finally {
            plaintext.fill(0)
        }
    }

    /** Overwrites and deletes the wrapped passphrase file and drops its dedicated Keystore key. */
    fun clearPassphrase() {
        synchronized(lock) {
            if (storageFile.isFile) {
                runCatching {
                    val len = storageFile.length()
                    if (len > 0L && len <= MAX_OVERWRITE_BYTES) {
                        RandomAccessFile(storageFile, "rws").use { raf ->
                            raf.seek(0L)
                            raf.write(ByteArray(len.toInt()))
                        }
                    }
                }
                storageFile.delete()
            }
            File(storageFile.parentFile, "${storageFile.name}.tmp").delete()
            runCatching { deleteKeystoreKey() }
            _hasSavedPassphrase.value = false
        }
    }

    private fun encodeUtf8(chars: CharArray): ByteArray {
        val encoder = Charsets.UTF_8.newEncoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
        val byteBuffer = encoder.encode(CharBuffer.wrap(chars))
        val out = ByteArray(byteBuffer.remaining())
        byteBuffer.get(out)
        if (byteBuffer.hasArray()) {
            byteBuffer.array().fill(0)
        }
        return out
    }

    private fun decodeUtf8(bytes: ByteArray): CharArray {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
        val charBuffer = decoder.decode(ByteBuffer.wrap(bytes))
        val out = CharArray(charBuffer.remaining())
        charBuffer.get(out)
        if (charBuffer.hasArray()) {
            charBuffer.array().fill('\u0000')
        }
        return out
    }

    companion object {
        const val KEY_ALIAS = "velora_backup_passphrase_v1"
        const val FILE_NAME = "velora_backup_passphrase.bin"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MAX_OVERWRITE_BYTES = 16_384L
        private val ASSOCIATED_DATA = "velora_backup_passphrase_v1".toByteArray(Charsets.UTF_8)

        private fun deleteKeyIfPresent(alias: String) {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(alias)) {
                keyStore.deleteEntry(alias)
            }
        }
    }
}
