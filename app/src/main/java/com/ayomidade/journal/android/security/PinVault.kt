package com.ayomidade.journal.android.security

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
private data class VaultPayload(
    val pinRecord: PinHashRecord? = null,
    val lockout: LockoutSnapshot = LockoutSnapshot(),
)

/**
 * Stores only the salted PBKDF2 hash record and lockout counter inside an AES-256-GCM
 * encrypted file backed by the Android Keystore. The raw PIN is never persisted.
 */
class PinVault(
    context: Context,
    private val crypto: KeystoreCrypto = KeystoreCrypto(KEY_ALIAS),
    fileName: String = VAULT_FILE_NAME,
    private val aad: ByteArray = AAD,
) {
    private val vaultFile = File(context.noBackupFilesDir, fileName)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()

    fun hasPin(): Boolean = synchronized(lock) {
        readPayload().pinRecord != null
    }

    fun getPinRecord(): PinHashRecord? = synchronized(lock) {
        readPayload().pinRecord
    }

    fun savePinRecord(record: PinHashRecord) = synchronized(lock) {
        val updated = readPayload().copy(
            pinRecord = record,
            lockout = LockoutPolicy.recordSuccess(),
        )
        writePayload(updated)
    }

    fun getLockout(): LockoutSnapshot = synchronized(lock) {
        readPayload().lockout
    }

    fun saveLockout(lockout: LockoutSnapshot) = synchronized(lock) {
        val updated = readPayload().copy(lockout = lockout)
        writePayload(updated)
    }

    fun clearPinRecord() = synchronized(lock) {
        if (vaultFile.exists()) {
            com.ayomidade.journal.android.media.EncryptedMediaFile.overwriteAndDelete(vaultFile)
        }
    }

    private fun readPayload(): VaultPayload {
        if (!vaultFile.exists()) return VaultPayload()
        val encrypted = vaultFile.readBytes()
        val plain = try {
            crypto.decrypt(encrypted, aad)
        } catch (cause: Exception) {
            throw SecurityException("Unable to decrypt PIN vault", cause)
        }
        return try {
            json.decodeFromString<VaultPayload>(plain.toString(Charsets.UTF_8))
        } catch (cause: Exception) {
            throw SecurityException("Unable to parse PIN vault", cause)
        } finally {
            plain.fill(0)
        }
    }

    private fun writePayload(payload: VaultPayload) {
        val encoded = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
        try {
            val encrypted = crypto.encrypt(encoded, aad)
            KeystoreCrypto.writeAtomically(vaultFile, encrypted)
        } finally {
            encoded.fill(0)
        }
    }

    companion object {
        private const val KEY_ALIAS = "ayomidade_pin_vault_v1"
        private const val VAULT_FILE_NAME = "ayomidade_pin_vault.bin"
        private val AAD = "ayomidade_pin_vault_v1".toByteArray(Charsets.UTF_8)
    }
}
