package com.ayomidade.journal.android.security

import android.content.Context
import java.io.File
import java.security.SecureRandom

/**
 * Generates and wraps a random 256-bit SQLCipher passphrase using an Android Keystore key.
 * Stored inside noBackupFilesDir so Android Auto Backup never copies the wrapped key off-device.
 */
class DatabaseKeyManager(
    context: Context,
    private val crypto: KeystoreCrypto = KeystoreCrypto(KEY_ALIAS),
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    private val keyFile = File(context.noBackupFilesDir, KEY_FILE_NAME)
    private val lock = Any()

    /**
     * Returns a fresh 32-byte passphrase array for SQLCipher.
     * Caller (or SupportOpenHelperFactory with clearPassphrase = true) should zeroize it after use.
     */
    fun getOrCreatePassphrase(): ByteArray = synchronized(lock) {
        if (keyFile.exists()) {
            val wrapped = keyFile.readBytes()
            return crypto.decrypt(wrapped, AAD)
        }
        val rawKey = ByteArray(KEY_LENGTH_BYTES)
        secureRandom.nextBytes(rawKey)
        val wrapped = crypto.encrypt(rawKey, AAD)
        KeystoreCrypto.writeAtomically(keyFile, wrapped)
        return rawKey
    }

    companion object {
        private const val KEY_ALIAS = "ayomidade_db_key_v1"
        private const val KEY_FILE_NAME = "ayomidade_db_key.bin"
        private const val KEY_LENGTH_BYTES = 32
        private val AAD = "ayomidade_db_key_v1".toByteArray(Charsets.UTF_8)
    }
}
