package com.ayomidade.journal.android.backup

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.CRC32
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Plain binary header preceding chunked AES-256-GCM ciphertext in a .journalbackup file.
 * Contains only framing and KDF parameters and never any journal content or counts.
 */
data class BackupHeader(
    val formatVersion: Int,
    val kdfName: String,
    val kdfParam1: Int,
    val kdfParam2: Int,
    val kdfParam3: Int,
    val chunkSize: Int,
    val salt: ByteArray,
    val noncePrefix: ByteArray,
    val rawBytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BackupHeader) return false
        return formatVersion == other.formatVersion &&
            kdfName == other.kdfName &&
            kdfParam1 == other.kdfParam1 &&
            kdfParam2 == other.kdfParam2 &&
            kdfParam3 == other.kdfParam3 &&
            chunkSize == other.chunkSize &&
            salt.contentEquals(other.salt) &&
            noncePrefix.contentEquals(other.noncePrefix) &&
            rawBytes.contentEquals(other.rawBytes)
    }

    override fun hashCode(): Int {
        var result = formatVersion
        result = 31 * result + kdfName.hashCode()
        result = 31 * result + kdfParam1
        result = 31 * result + chunkSize
        result = 31 * result + salt.contentHashCode()
        result = 31 * result + noncePrefix.contentHashCode()
        return result
    }
}

/**
 * Implements PBKDF2WithHmacSHA256 key derivation, plain header encoding/decoding, and streaming
 * chunked AES-256-GCM encryption for .journalbackup files. Every chunk is authenticated with a
 * unique nonce (noncePrefix || chunkIndex) and AAD binding the full header, chunk index, and
 * final-chunk flag so truncation, reordering, trailing bytes, or any flipped byte fails.
 */
class BackupCrypto(
    private val defaultIterations: Int = DEFAULT_ITERATIONS,
    private val minIterations: Int = DEFAULT_ITERATIONS,
    private val defaultChunkSize: Int = DEFAULT_CHUNK_SIZE,
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    init {
        require(defaultIterations in 1..MAX_ITERATIONS)
        require(minIterations in 1..defaultIterations)
        require(defaultChunkSize in MIN_CHUNK_SIZE..MAX_CHUNK_SIZE)
    }

    fun newHeader(
        formatVersion: Int = CURRENT_FORMAT_VERSION,
        kdfName: String = KDF_PBKDF2_SHA256,
        iterations: Int = defaultIterations,
        chunkSize: Int = defaultChunkSize,
    ): BackupHeader {
        val salt = ByteArray(SALT_LENGTH).also(secureRandom::nextBytes)
        val noncePrefix = ByteArray(NONCE_PREFIX_LENGTH).also(secureRandom::nextBytes)
        val raw = encodeHeaderBytes(
            formatVersion = formatVersion,
            kdfName = kdfName,
            kdfParam1 = iterations,
            kdfParam2 = 0,
            kdfParam3 = 0,
            chunkSize = chunkSize,
            salt = salt,
            noncePrefix = noncePrefix,
        )
        return BackupHeader(
            formatVersion = formatVersion,
            kdfName = kdfName,
            kdfParam1 = iterations,
            kdfParam2 = 0,
            kdfParam3 = 0,
            chunkSize = chunkSize,
            salt = salt,
            noncePrefix = noncePrefix,
            rawBytes = raw,
        )
    }

    fun deriveKey(passphrase: CharArray, header: BackupHeader): ByteArray {
        val spec = PBEKeySpec(passphrase, header.salt, header.kdfParam1, KEY_BITS)
        try {
            val factory = SecretKeyFactory.getInstance(header.kdfName)
            val secret = factory.generateSecret(spec)
            return secret.encoded ?: throw BackupException.CorruptFile()
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException.CorruptFile(e)
        } finally {
            spec.clearPassword()
        }
    }

    fun readHeader(input: InputStream): BackupHeader {
        val recorder = ByteArrayOutputStream(128)
        val recording = object : InputStream() {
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
        }
        val dataIn = DataInputStream(recording)
        try {
            val magic = ByteArray(MAGIC.size)
            dataIn.readFully(magic)
            if (!magic.contentEquals(MAGIC)) throw BackupException.CorruptFile()

            val formatVersion = dataIn.readInt()
            val kdfNameLen = dataIn.readUnsignedShort()
            if (kdfNameLen !in 1..MAX_KDF_NAME_LENGTH) throw BackupException.CorruptFile()
            val kdfNameBytes = ByteArray(kdfNameLen)
            dataIn.readFully(kdfNameBytes)
            val kdfName = String(kdfNameBytes, Charsets.UTF_8)

            val kdfParam1 = dataIn.readInt()
            val kdfParam2 = dataIn.readInt()
            val kdfParam3 = dataIn.readInt()
            val chunkSize = dataIn.readInt()

            val saltLen = dataIn.readUnsignedShort()
            if (saltLen !in MIN_SALT_LENGTH..MAX_SALT_LENGTH) throw BackupException.CorruptFile()
            val salt = ByteArray(saltLen)
            dataIn.readFully(salt)

            val noncePrefixLen = dataIn.readUnsignedShort()
            if (noncePrefixLen != NONCE_PREFIX_LENGTH) throw BackupException.CorruptFile()
            val noncePrefix = ByteArray(noncePrefixLen)
            dataIn.readFully(noncePrefix)

            val bodyWithoutCrc = recorder.toByteArray()
            val expectedCrc = dataIn.readInt()
            val actualCrc = crc32(bodyWithoutCrc)
            if (actualCrc != expectedCrc) throw BackupException.CorruptFile()

            if (formatVersion <= 0) throw BackupException.CorruptFile()
            if (formatVersion > CURRENT_FORMAT_VERSION) {
                throw BackupException.UnsupportedVersion(formatVersion)
            }
            if (kdfName != KDF_PBKDF2_SHA256) {
                throw BackupException.UnsupportedVersion()
            }
            if (kdfParam1 !in minIterations..MAX_ITERATIONS || kdfParam2 != 0 || kdfParam3 != 0) {
                throw BackupException.CorruptFile()
            }
            if (chunkSize !in MIN_CHUNK_SIZE..MAX_CHUNK_SIZE) {
                throw BackupException.CorruptFile()
            }

            return BackupHeader(
                formatVersion = formatVersion,
                kdfName = kdfName,
                kdfParam1 = kdfParam1,
                kdfParam2 = kdfParam2,
                kdfParam3 = kdfParam3,
                chunkSize = chunkSize,
                salt = salt,
                noncePrefix = noncePrefix,
                rawBytes = recorder.toByteArray(),
            )
        } catch (e: BackupException) {
            throw e
        } catch (e: EOFException) {
            throw BackupException.CorruptFile(e)
        } catch (e: IOException) {
            throw BackupException.IoError(e)
        }
    }

    fun openEncryptingStream(
        output: OutputStream,
        passphrase: CharArray,
        formatVersion: Int = CURRENT_FORMAT_VERSION,
        onKeyDerived: () -> Unit = {},
    ): ChunkedGcmOutputStream {
        val header = newHeader(formatVersion = formatVersion)
        val key = deriveKey(passphrase, header)
        onKeyDerived()
        try {
            output.write(header.rawBytes)
            return ChunkedGcmOutputStream(
                underlying = output,
                rawKey = key,
                aadPrefix = header.rawBytes,
                noncePrefix = header.noncePrefix,
                chunkSize = header.chunkSize,
            )
        } finally {
            key.fill(0)
        }
    }

    fun openDecryptingStream(
        input: InputStream,
        passphrase: CharArray,
        onKeyDerived: () -> Unit = {},
    ): ChunkedGcmInputStream {
        val header = readHeader(input)
        val key = deriveKey(passphrase, header)
        onKeyDerived()
        try {
            return ChunkedGcmInputStream(
                underlying = input,
                rawKey = key,
                aadPrefix = header.rawBytes,
                noncePrefix = header.noncePrefix,
                chunkSize = header.chunkSize,
                firstChunkAuthFailureIsWrongPassphrase = true,
            )
        } finally {
            key.fill(0)
        }
    }

    companion object {
        val MAGIC: ByteArray = "AYOMBKUP".toByteArray(Charsets.US_ASCII)
        const val CURRENT_FORMAT_VERSION = 6
        const val KDF_PBKDF2_SHA256 = "PBKDF2WithHmacSHA256"
        const val DEFAULT_ITERATIONS = 600_000
        const val MAX_ITERATIONS = 10_000_000
        const val KEY_BITS = 256
        const val KEY_BYTES = KEY_BITS / 8
        const val SALT_LENGTH = 16
        const val MIN_SALT_LENGTH = 16
        const val MAX_SALT_LENGTH = 64
        const val NONCE_PREFIX_LENGTH = 8
        const val GCM_NONCE_LENGTH = 12
        const val GCM_TAG_BITS = 128
        const val GCM_TAG_BYTES = GCM_TAG_BITS / 8
        const val DEFAULT_CHUNK_SIZE = 1_048_576
        const val MIN_CHUNK_SIZE = 4_096
        const val MAX_CHUNK_SIZE = 16_777_216
        private const val MAX_KDF_NAME_LENGTH = 64
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val FLAG_NON_FINAL: Byte = 0x00
        const val FLAG_FINAL: Byte = 0x01

        fun encodeHeaderBytes(
            formatVersion: Int,
            kdfName: String,
            kdfParam1: Int,
            kdfParam2: Int,
            kdfParam3: Int,
            chunkSize: Int,
            salt: ByteArray,
            noncePrefix: ByteArray,
        ): ByteArray {
            val kdfBytes = kdfName.toByteArray(Charsets.UTF_8)
            val baos = ByteArrayOutputStream(128)
            val out = DataOutputStream(baos)
            out.write(MAGIC)
            out.writeInt(formatVersion)
            out.writeShort(kdfBytes.size)
            out.write(kdfBytes)
            out.writeInt(kdfParam1)
            out.writeInt(kdfParam2)
            out.writeInt(kdfParam3)
            out.writeInt(chunkSize)
            out.writeShort(salt.size)
            out.write(salt)
            out.writeShort(noncePrefix.size)
            out.write(noncePrefix)
            out.flush()
            val body = baos.toByteArray()
            out.writeInt(crc32(body))
            out.flush()
            return baos.toByteArray()
        }

        private fun crc32(bytes: ByteArray): Int {
            val crc = CRC32()
            crc.update(bytes)
            return crc.value.toInt()
        }

        internal fun buildNonce(prefix: ByteArray, chunkIndex: Int): ByteArray {
            return ByteBuffer.allocate(GCM_NONCE_LENGTH)
                .put(prefix)
                .putInt(chunkIndex)
                .array()
        }

        internal fun buildAad(prefix: ByteArray, chunkIndex: Int, flags: Byte): ByteArray {
            return ByteBuffer.allocate(prefix.size + 5)
                .put(prefix)
                .putInt(chunkIndex)
                .put(flags)
                .array()
        }
    }
}

class ChunkedGcmOutputStream(
    private val underlying: OutputStream,
    rawKey: ByteArray,
    aadPrefix: ByteArray,
    noncePrefix: ByteArray,
    private val chunkSize: Int,
    private val closeUnderlying: Boolean = true,
) : OutputStream() {
    init {
        require(rawKey.size == BackupCrypto.KEY_BYTES)
        require(noncePrefix.size == BackupCrypto.NONCE_PREFIX_LENGTH)
        require(chunkSize in BackupCrypto.MIN_CHUNK_SIZE..BackupCrypto.MAX_CHUNK_SIZE)
    }

    private val keyBytes = rawKey.copyOf()
    private val aadPrefixCopy = aadPrefix.copyOf()
    private val noncePrefixCopy = noncePrefix.copyOf()
    private val buffer = ByteArray(chunkSize)
    private var buffered = 0
    private var chunkIndex = 0
    private var closed = false
    private val dataOut = DataOutputStream(underlying)

    override fun write(b: Int) {
        checkNotClosed()
        buffer[buffered++] = b.toByte()
        if (buffered == chunkSize) {
            emitChunk(isFinal = false)
        }
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        checkNotClosed()
        if (off < 0 || len < 0 || off + len > b.size) throw IndexOutOfBoundsException()
        var offset = off
        var remaining = len
        while (remaining > 0) {
            val space = chunkSize - buffered
            val toCopy = minOf(space, remaining)
            System.arraycopy(b, offset, buffer, buffered, toCopy)
            buffered += toCopy
            offset += toCopy
            remaining -= toCopy
            if (buffered == chunkSize) {
                emitChunk(isFinal = false)
            }
        }
    }

    override fun flush() {
        if (!closed) underlying.flush()
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            emitChunk(isFinal = true)
            dataOut.flush()
        } finally {
            buffer.fill(0)
            keyBytes.fill(0)
            if (closeUnderlying) {
                runCatching { underlying.close() }
            }
        }
    }

    private fun checkNotClosed() {
        if (closed) throw IOException("Stream is closed")
    }

    private fun emitChunk(isFinal: Boolean) {
        val flags = if (isFinal) BackupCrypto.FLAG_FINAL else BackupCrypto.FLAG_NON_FINAL
        val nonce = BackupCrypto.buildNonce(noncePrefixCopy, chunkIndex)
        val aad = BackupCrypto.buildAad(aadPrefixCopy, chunkIndex, flags)
        val cipher = Cipher.getInstance(BackupCrypto.TRANSFORMATION)
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            GCMParameterSpec(BackupCrypto.GCM_TAG_BITS, nonce),
        )
        cipher.updateAAD(aad)
        val ciphertext = cipher.doFinal(buffer, 0, buffered)
        dataOut.writeByte(flags.toInt())
        dataOut.writeInt(ciphertext.size)
        dataOut.write(ciphertext)
        buffered = 0
        if (!isFinal) {
            if (chunkIndex == Int.MAX_VALUE) {
                throw IOException("Backup exceeds maximum chunk count")
            }
            chunkIndex++
        }
    }
}

class ChunkedGcmInputStream(
    private val underlying: InputStream,
    rawKey: ByteArray,
    aadPrefix: ByteArray,
    noncePrefix: ByteArray,
    private val chunkSize: Int,
    private val firstChunkAuthFailureIsWrongPassphrase: Boolean,
    private val closeUnderlying: Boolean = true,
) : InputStream() {
    init {
        require(rawKey.size == BackupCrypto.KEY_BYTES)
        require(noncePrefix.size == BackupCrypto.NONCE_PREFIX_LENGTH)
        require(chunkSize in BackupCrypto.MIN_CHUNK_SIZE..BackupCrypto.MAX_CHUNK_SIZE)
    }

    private val keyBytes = rawKey.copyOf()
    private val aadPrefixCopy = aadPrefix.copyOf()
    private val noncePrefixCopy = noncePrefix.copyOf()
    private val dataIn = DataInputStream(underlying)
    private var plain = ByteArray(0)
    private var plainPos = 0
    private var chunkIndex = 0
    private var sawFinal = false
    private var closed = false

    override fun read(): Int {
        val single = ByteArray(1)
        val n = read(single, 0, 1)
        return if (n <= 0) -1 else single[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (closed) throw IOException("Stream is closed")
        if (off < 0 || len < 0 || off + len > b.size) throw IndexOutOfBoundsException()
        if (len == 0) return 0
        while (plainPos >= plain.size) {
            if (sawFinal) return -1
            readNextChunk()
        }
        val toCopy = minOf(len, plain.size - plainPos)
        System.arraycopy(plain, plainPos, b, off, toCopy)
        plainPos += toCopy
        return toCopy
    }

    /** Consumes any remaining bytes so the final GCM tag and trailing-byte EOF are verified. */
    fun drainAndVerifyEof() {
        val discard = ByteArray(4_096)
        while (read(discard, 0, discard.size) != -1) {
            // Drain remaining authenticated chunk bytes.
        }
        if (!sawFinal) throw BackupException.CorruptFile()
    }

    override fun close() {
        if (closed) return
        closed = true
        plain.fill(0)
        keyBytes.fill(0)
        if (closeUnderlying) {
            runCatching { underlying.close() }
        }
    }

    private fun readNextChunk() {
        val flagInt = try {
            underlying.read()
        } catch (e: IOException) {
            throw BackupException.IoError(e)
        }
        if (flagInt < 0) throw BackupException.CorruptFile()
        val flags = flagInt.toByte()
        if (flags != BackupCrypto.FLAG_NON_FINAL && flags != BackupCrypto.FLAG_FINAL) {
            throw BackupException.CorruptFile()
        }

        val cipherLen = try {
            dataIn.readInt()
        } catch (e: EOFException) {
            throw BackupException.CorruptFile(e)
        } catch (e: IOException) {
            throw BackupException.IoError(e)
        }
        val maxCipherLen = chunkSize + BackupCrypto.GCM_TAG_BYTES
        if (cipherLen < BackupCrypto.GCM_TAG_BYTES || cipherLen > maxCipherLen) {
            throw BackupException.CorruptFile()
        }

        val ciphertext = ByteArray(cipherLen)
        try {
            dataIn.readFully(ciphertext)
        } catch (e: EOFException) {
            throw BackupException.CorruptFile(e)
        } catch (e: IOException) {
            throw BackupException.IoError(e)
        }

        val nonce = BackupCrypto.buildNonce(noncePrefixCopy, chunkIndex)
        val aad = BackupCrypto.buildAad(aadPrefixCopy, chunkIndex, flags)
        val decrypted = try {
            val cipher = Cipher.getInstance(BackupCrypto.TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(BackupCrypto.GCM_TAG_BITS, nonce),
            )
            cipher.updateAAD(aad)
            cipher.doFinal(ciphertext)
        } catch (e: AEADBadTagException) {
            if (chunkIndex == 0 && firstChunkAuthFailureIsWrongPassphrase) {
                throw BackupException.WrongPassphrase(e)
            } else {
                throw BackupException.CorruptFile(e)
            }
        } catch (e: Exception) {
            throw BackupException.CorruptFile(e)
        }

        if (flags == BackupCrypto.FLAG_FINAL) {
            sawFinal = true
            val trailing = try {
                underlying.read()
            } catch (e: IOException) {
                throw BackupException.IoError(e)
            }
            if (trailing != -1) {
                decrypted.fill(0)
                throw BackupException.CorruptFile()
            }
        } else {
            if (chunkIndex == Int.MAX_VALUE) {
                decrypted.fill(0)
                throw BackupException.CorruptFile()
            }
            chunkIndex++
        }

        plain.fill(0)
        plain = decrypted
        plainPos = 0
    }
}
