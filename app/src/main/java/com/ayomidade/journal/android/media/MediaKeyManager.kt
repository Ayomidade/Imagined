package com.ayomidade.journal.android.media

import android.content.Context
import com.ayomidade.journal.android.security.KeystoreCrypto
import java.io.File
import java.security.SecureRandom

/**
 * Generates and wraps a random 256-bit media encryption key using an Android Keystore key,
 * matching DatabaseKeyManager. Stored in noBackupFilesDir so Auto Backup excludes it.
 */
class MediaKeyManager(
    context: Context,
    private val wrapKey: (plaintext: ByteArray, aad: ByteArray) -> ByteArray = defaultWrapKey(),
    private val unwrapKey: (payload: ByteArray, aad: ByteArray) -> ByteArray = defaultUnwrapKey(),
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    private val keyFile = File(context.noBackupFilesDir, KEY_FILE_NAME)
    private val lock = Any()
    private var cachedKey: ByteArray? = null

    /** Returns a fresh 32-byte copy of the media key. Caller must zeroize it after use. */
    fun getOrCreateKeyCopy(): ByteArray = synchronized(lock) {
        val existing = cachedKey
        if (existing != null) {
            return existing.copyOf()
        }
        val resolved = if (keyFile.exists()) {
            val wrapped = keyFile.readBytes()
            unwrapKey(wrapped, AAD)
        } else {
            val rawKey = ByteArray(KEY_LENGTH_BYTES)
            secureRandom.nextBytes(rawKey)
            val wrapped = wrapKey(rawKey, AAD)
            KeystoreCrypto.writeAtomically(keyFile, wrapped)
            rawKey
        }
        require(resolved.size == KEY_LENGTH_BYTES) { "Unwrapped media key has invalid length" }
        cachedKey = resolved
        resolved.copyOf()
    }

    inline fun <T> withKey(block: (ByteArray) -> T): T {
        val copy = getOrCreateKeyCopy()
        return try {
            block(copy)
        } finally {
            copy.fill(0)
        }
    }

    fun clearCachedKey() = synchronized(lock) {
        cachedKey?.fill(0)
        cachedKey = null
    }

    companion object {
        private const val KEY_ALIAS = "ayomidade_media_key_v1"
        private const val KEY_FILE_NAME = "ayomidade_media_key.bin"
        private const val KEY_LENGTH_BYTES = 32
        private val AAD = "ayomidade_media_key_v1".toByteArray(Charsets.UTF_8)

        private fun defaultWrapKey(): (ByteArray, ByteArray) -> ByteArray {
            val crypto by lazy { KeystoreCrypto(KEY_ALIAS) }
            return { plaintext, aad -> crypto.encrypt(plaintext, aad) }
        }

        private fun defaultUnwrapKey(): (ByteArray, ByteArray) -> ByteArray {
            val crypto by lazy { KeystoreCrypto(KEY_ALIAS) }
            return { payload, aad -> crypto.decrypt(payload, aad) }
        }
    }
}
