package com.ayomidade.journal.android.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import kotlin.system.measureTimeMillis

class BackupCryptoTest {

    // Fast iterations and minimum chunk size (4 KB) so exhaustive byte-flip and truncation tests
    // cover every byte across multiple chunks quickly.
    private val fastCrypto = BackupCrypto(
        defaultIterations = 100,
        minIterations = 100,
        defaultChunkSize = BackupCrypto.MIN_CHUNK_SIZE,
    )

    private val passphrase = "correct-horse-battery-staple"

    private fun encrypt(crypto: BackupCrypto, plaintext: ByteArray, pass: String): ByteArray {
        val out = ByteArrayOutputStream()
        crypto.openEncryptingStream(out, pass.toCharArray()).use { gcm ->
            gcm.write(plaintext)
        }
        return out.toByteArray()
    }

    private fun decrypt(crypto: BackupCrypto, ciphertext: ByteArray, pass: String): ByteArray {
        val out = ByteArrayOutputStream()
        crypto.openDecryptingStream(ByteArrayInputStream(ciphertext), pass.toCharArray()).use { gcm ->
            val buf = ByteArray(1_024)
            while (true) {
                val n = gcm.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
            }
            gcm.drainAndVerifyEof()
        }
        return out.toByteArray()
    }

    @Test
    fun roundTrip_emptyExactChunkAndMultiChunkPayloads() {
        val rng = SecureRandom()
        val sizes = listOf(0, 1, 17, 4_095, 4_096, 4_097, 8_192, 13_579)
        for (size in sizes) {
            val plain = ByteArray(size).also(rng::nextBytes)
            val encrypted = encrypt(fastCrypto, plain, passphrase)
            val decrypted = decrypt(fastCrypto, encrypted, passphrase)
            assertArrayEquals("Mismatch for size $size", plain, decrypted)
        }
    }

    @Test
    fun plainHeader_doesNotLeakPlaintextContent() {
        val secretText = "SuperSecretJournalTitle_9948271"
        val encrypted = encrypt(fastCrypto, secretText.toByteArray(Charsets.UTF_8), passphrase)
        val asAscii = String(encrypted, Charsets.ISO_8859_1)
        assertTrue(asAscii.startsWith("AYOMBKUP"))
        assertFalse(asAscii.contains(secretText))
    }

    @Test
    fun wrongPassphrase_throwsWrongPassphrase() {
        val encrypted = encrypt(fastCrypto, "Private thoughts".toByteArray(), passphrase)
        try {
            decrypt(fastCrypto, encrypted, "wrong-passphrase-12345")
            fail("Expected WrongPassphrase")
        } catch (_: BackupException.WrongPassphrase) {
            // Expected.
        }
    }

    @Test
    fun flippedByteAnywhereInFile_failsVerification() {
        // 3 chunks (4096 + 4096 + 123 = 8315 bytes) to exercise header, middle, and final frames.
        val plain = ByteArray(8_315) { (it * 31).toByte() }
        val encrypted = encrypt(fastCrypto, plain, passphrase)
        assertTrue("Expected multi-chunk ciphertext", encrypted.size > 8_315 + 100)

        for (index in encrypted.indices) {
            val tampered = encrypted.copyOf()
            tampered[index] = (tampered[index].toInt() xor 0x01).toByte()
            try {
                decrypt(fastCrypto, tampered, passphrase)
                fail("Expected decryption to fail when byte $index of ${encrypted.size} was flipped")
            } catch (_: BackupException) {
                // Expected (CorruptFile for header/subsequent chunks, or WrongPassphrase on chunk 0 tag).
            }
        }
    }

    @Test
    fun truncatedAtAnyLength_failsVerification() {
        val plain = ByteArray(8_315) { (it * 17).toByte() }
        val encrypted = encrypt(fastCrypto, plain, passphrase)

        // Check every single length in the header, around chunk boundaries, and a full dense sweep.
        for (len in 0 until encrypted.size) {
            val truncated = encrypted.copyOf(len)
            try {
                decrypt(fastCrypto, truncated, passphrase)
                fail("Expected failure when truncated to $len of ${encrypted.size} bytes")
            } catch (_: BackupException) {
                // Expected.
            }
        }
    }

    @Test
    fun trailingByteAppended_failsVerification() {
        val plain = "Exact payload".toByteArray()
        val encrypted = encrypt(fastCrypto, plain, passphrase)
        val withTrailing = encrypted + byteArrayOf(0x00)
        try {
            decrypt(fastCrypto, withTrailing, passphrase)
            fail("Expected failure when trailing byte is appended")
        } catch (_: BackupException.CorruptFile) {
            // Expected.
        }
    }

    @Test
    fun swappedChunks_failsVerification() {
        // 3 chunks: chunk 0 (non-final), chunk 1 (non-final), chunk 2 (final).
        val plain = ByteArray(4_096 * 2 + 50) { (it % 251).toByte() }
        val encrypted = encrypt(fastCrypto, plain, passphrase)
        val header = fastCrypto.readHeader(ByteArrayInputStream(encrypted))
        val hLen = header.rawBytes.size
        val c0Len = ByteBuffer.wrap(encrypted, hLen + 1, 4).int
        val frame0Size = 1 + 4 + c0Len
        val c1Len = ByteBuffer.wrap(encrypted, hLen + frame0Size + 1, 4).int
        val frame1Size = 1 + 4 + c1Len

        val swapped = ByteArrayOutputStream().apply {
            write(encrypted, 0, hLen)
            write(encrypted, hLen + frame0Size, frame1Size)
            write(encrypted, hLen, frame0Size)
            write(encrypted, hLen + frame0Size + frame1Size, encrypted.size - (hLen + frame0Size + frame1Size))
        }.toByteArray()

        try {
            decrypt(fastCrypto, swapped, passphrase)
            fail("Expected swapped chunks to fail authentication")
        } catch (_: BackupException) {
            // Expected.
        }
    }

    @Test
    fun newerFormatVersion_throwsUnsupportedVersion() {
        val headerBytes = BackupCrypto.encodeHeaderBytes(
            formatVersion = BackupCrypto.CURRENT_FORMAT_VERSION + 1,
            kdfName = BackupCrypto.KDF_PBKDF2_SHA256,
            kdfParam1 = BackupCrypto.DEFAULT_ITERATIONS,
            kdfParam2 = 0,
            kdfParam3 = 0,
            chunkSize = BackupCrypto.DEFAULT_CHUNK_SIZE,
            salt = ByteArray(16) { 1 },
            noncePrefix = ByteArray(8) { 2 },
        )
        try {
            fastCrypto.readHeader(ByteArrayInputStream(headerBytes))
            fail("Expected UnsupportedVersion")
        } catch (_: BackupException.UnsupportedVersion) {
            // Expected.
        }
    }

    @Test
    fun productionKdf_600kIterationsRoundTripAndTiming() {
        val prodCrypto = BackupCrypto()
        assertEquals(600_000, BackupCrypto.DEFAULT_ITERATIONS)
        val header = prodCrypto.newHeader()
        assertEquals(BackupCrypto.KDF_PBKDF2_SHA256, header.kdfName)
        assertEquals(600_000, header.kdfParam1)
        assertEquals(16, header.salt.size)
        assertEquals(BackupCrypto.DEFAULT_CHUNK_SIZE, header.chunkSize)

        var derived: ByteArray
        val elapsedMs = measureTimeMillis {
            derived = prodCrypto.deriveKey(passphrase.toCharArray(), header)
        }
        assertEquals(32, derived.size)
        println("PBKDF2_600K_MS=$elapsedMs")
        derived.fill(0)

        val payload = "Verified with 600,000 PBKDF2 iterations".toByteArray()
        val encrypted = encrypt(prodCrypto, payload, passphrase)
        assertArrayEquals(payload, decrypt(prodCrypto, encrypted, passphrase))
    }

    @Test
    fun passphraseStrength_classifiesAsExpected() {
        assertEquals(PassphraseStrength.EMPTY, evaluatePassphraseStrength(""))
        assertEquals(PassphraseStrength.TOO_SHORT, evaluatePassphraseStrength("short1234"))
        assertEquals(PassphraseStrength.FAIR, evaluatePassphraseStrength("abcdefghij"))
        assertEquals(PassphraseStrength.GOOD, evaluatePassphraseStrength("QuietRiver42"))
        assertEquals(PassphraseStrength.STRONG, evaluatePassphraseStrength("Quiet-River-42-Lantern!"))
        assertEquals(PassphraseStrength.STRONG, evaluatePassphraseStrength("amber notebook rain"))
    }
}
