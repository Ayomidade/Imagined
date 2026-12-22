package com.ayomidade.journal.android.media

import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Chunked random-access AES-256-GCM container format for on-device media.
 *
 * Fixed 36-byte big-endian header:
 * - magic: 8 bytes ("AYOMMED1")
 * - version: int32 (1)
 * - chunkSize: int32 (default 65536)
 * - plaintextLength: int64 (>= 0)
 * - noncePrefix: 8 random bytes
 * - headerCrc32: int32 (CRC32 over first 32 bytes)
 *
 * Chunk i starts at byte offset 36 + i * (chunkSize + 16).
 * Nonce = noncePrefix (8) || chunkIndex (4 BE).
 * AAD = bindingId (UTF-8) || 0x00 || chunkIndex (4 BE) || plaintextLength (8 BE) || chunkSize (4 BE) || header (36).
 */
object EncryptedMediaFile {
    private val MAGIC = "AYOMMED1".toByteArray(Charsets.US_ASCII)
    const val FORMAT_VERSION = 1
    const val HEADER_SIZE = 36
    const val GCM_TAG_BYTES = 16
    const val GCM_TAG_BITS = 128
    const val KEY_BYTES = 32
    const val NONCE_PREFIX_BYTES = 8
    const val NONCE_BYTES = 12
    const val MIN_CHUNK_SIZE = 1024
    const val MAX_CHUNK_SIZE = 1024 * 1024

    private val secureRandom = SecureRandom()

    data class Header(
        val version: Int,
        val chunkSize: Int,
        val plaintextLength: Long,
        val noncePrefix: ByteArray,
        val rawBytes: ByteArray
    ) {
        val chunkCount: Int
            get() = if (plaintextLength == 0L) {
                0
            } else {
                val count = (plaintextLength + chunkSize.toLong() - 1L) / chunkSize.toLong()
                count.toInt()
            }

        val expectedFileSize: Long
            get() = HEADER_SIZE.toLong() + plaintextLength + chunkCount.toLong() * GCM_TAG_BYTES.toLong()
    }

    fun mediaBindingId(uuid: String): String = "media:$uuid"
    fun thumbnailBindingId(uuid: String): String = "thumb:$uuid"

    fun writeBytes(
        targetFile: File,
        plaintext: ByteArray,
        key: ByteArray,
        bindingId: String,
        chunkSize: Int = MediaLimits.DEFAULT_CHUNK_SIZE
    ): String {
        return writeFromStream(
            targetFile = targetFile,
            input = ByteArrayInputStream(plaintext),
            plaintextLength = plaintext.size.toLong(),
            key = key,
            bindingId = bindingId,
            chunkSize = chunkSize
        )
    }

    /**
     * Streams exactly [plaintextLength] bytes from [input] into an encrypted temp file, syncs it,
     * and renames it atomically onto [targetFile]. Returns lowercase hex SHA-256 of plaintext.
     */
    fun writeFromStream(
        targetFile: File,
        input: InputStream,
        plaintextLength: Long,
        key: ByteArray,
        bindingId: String,
        chunkSize: Int = MediaLimits.DEFAULT_CHUNK_SIZE,
        onBytesWritten: (Int) -> Unit = {}
    ): String {
        require(key.size == KEY_BYTES) { "Media key must be 32 bytes" }
        require(chunkSize in MIN_CHUNK_SIZE..MAX_CHUNK_SIZE) { "Invalid chunk size" }
        require(plaintextLength >= 0L) { "Plaintext length must be non-negative" }
        require(bindingId.isNotEmpty()) { "Binding id must not be empty" }

        val chunkCountLong = if (plaintextLength == 0L) {
            0L
        } else {
            (plaintextLength + chunkSize.toLong() - 1L) / chunkSize.toLong()
        }
        require(chunkCountLong <= Int.MAX_VALUE.toLong()) { "File exceeds maximum chunk count" }
        val chunkCount = chunkCountLong.toInt()

        val parent = targetFile.parentFile
            ?: throw MediaException.IoError("Target file has no parent directory")
        if (!parent.exists() && !parent.mkdirs()) {
            throw MediaException.IoError("Could not create media directory")
        }

        val tempFile = File(parent, "${targetFile.name}.tmp")
        val noncePrefix = ByteArray(NONCE_PREFIX_BYTES).also { secureRandom.nextBytes(it) }
        val headerBytes = buildHeader(chunkSize, plaintextLength, noncePrefix)
        val secretKey = SecretKeySpec(key, "AES")
        val digest = MessageDigest.getInstance("SHA-256")
        val plainBuffer = ByteArray(chunkSize)
        val cipherBuffer = ByteArray(chunkSize + GCM_TAG_BYTES)
        var succeeded = false

        try {
            FileOutputStream(tempFile).use { fos ->
                fos.write(headerBytes)
                var remaining = plaintextLength
                for (chunkIndex in 0 until chunkCount) {
                    val toRead = minOf(chunkSize.toLong(), remaining).toInt()
                    readFullyExact(input, plainBuffer, toRead)
                    digest.update(plainBuffer, 0, toRead)

                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    val nonce = buildNonce(noncePrefix, chunkIndex)
                    cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, nonce))
                    cipher.updateAAD(buildAad(bindingId, chunkIndex, plaintextLength, chunkSize, headerBytes))
                    val written = cipher.doFinal(plainBuffer, 0, toRead, cipherBuffer, 0)
                    fos.write(cipherBuffer, 0, written)

                    remaining -= toRead.toLong()
                    onBytesWritten(toRead)
                }

                // Ensure the stream does not contain unexpected trailing bytes.
                if (input.read() != -1) {
                    throw MediaException.CorruptFile("Input stream exceeded declared plaintext length")
                }

                fos.flush()
                fos.fd.sync()
            }

            if (targetFile.exists() && !tempFile.renameTo(targetFile)) {
                if (!targetFile.delete() || !tempFile.renameTo(targetFile)) {
                    throw MediaException.IoError("Could not replace target media file")
                }
            } else if (!targetFile.exists() && !tempFile.renameTo(targetFile)) {
                throw MediaException.IoError("Could not finalize encrypted media file")
            }
            succeeded = true
            return digest.digest().toHexLower()
        } catch (e: MediaException) {
            throw e
        } catch (e: GeneralSecurityException) {
            throw MediaException.CorruptFile("Failed to encrypt media", e)
        } catch (e: IOException) {
            throw MediaException.IoError("Failed to write encrypted media", e)
        } finally {
            plainBuffer.fill(0)
            cipherBuffer.fill(0)
            if (!succeeded) {
                overwriteAndDelete(tempFile)
            }
        }
    }

    internal fun buildHeader(chunkSize: Int, plaintextLength: Long, noncePrefix: ByteArray): ByteArray {
        val buf = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
        buf.put(MAGIC)
        buf.putInt(FORMAT_VERSION)
        buf.putInt(chunkSize)
        buf.putLong(plaintextLength)
        buf.put(noncePrefix)
        val array = buf.array()
        val crc = CRC32().apply { update(array, 0, HEADER_SIZE - 4) }.value.toInt()
        buf.putInt(crc)
        return array
    }

    internal fun parseHeader(raw: ByteArray): Header {
        if (raw.size != HEADER_SIZE) {
            throw MediaException.CorruptFile("Invalid media header length")
        }
        for (i in MAGIC.indices) {
            if (raw[i] != MAGIC[i]) {
                throw MediaException.CorruptFile("Invalid media header magic")
            }
        }
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
        buf.position(MAGIC.size)
        val version = buf.int
        if (version != FORMAT_VERSION) {
            throw MediaException.CorruptFile("Unsupported media version $version")
        }
        val chunkSize = buf.int
        if (chunkSize !in MIN_CHUNK_SIZE..MAX_CHUNK_SIZE) {
            throw MediaException.CorruptFile("Invalid media chunk size")
        }
        val plaintextLength = buf.long
        if (plaintextLength < 0L) {
            throw MediaException.CorruptFile("Negative media length")
        }
        val noncePrefix = ByteArray(NONCE_PREFIX_BYTES)
        buf.get(noncePrefix)
        val storedCrc = buf.int
        val computedCrc = CRC32().apply { update(raw, 0, HEADER_SIZE - 4) }.value.toInt()
        if (storedCrc != computedCrc) {
            throw MediaException.CorruptFile("Media header checksum mismatch")
        }
        val chunkCountLong = if (plaintextLength == 0L) {
            0L
        } else {
            (plaintextLength + chunkSize.toLong() - 1L) / chunkSize.toLong()
        }
        if (chunkCountLong > Int.MAX_VALUE.toLong()) {
            throw MediaException.CorruptFile("Media chunk count overflow")
        }
        return Header(
            version = version,
            chunkSize = chunkSize,
            plaintextLength = plaintextLength,
            noncePrefix = noncePrefix,
            rawBytes = raw.copyOf()
        )
    }

    internal fun buildNonce(noncePrefix: ByteArray, chunkIndex: Int): ByteArray {
        val out = ByteArray(NONCE_BYTES)
        System.arraycopy(noncePrefix, 0, out, 0, NONCE_PREFIX_BYTES)
        out[8] = (chunkIndex ushr 24).toByte()
        out[9] = (chunkIndex ushr 16).toByte()
        out[10] = (chunkIndex ushr 8).toByte()
        out[11] = chunkIndex.toByte()
        return out
    }

    internal fun buildAad(
        bindingId: String,
        chunkIndex: Int,
        plaintextLength: Long,
        chunkSize: Int,
        headerBytes: ByteArray
    ): ByteArray {
        val idBytes = bindingId.toByteArray(Charsets.UTF_8)
        val buf = ByteBuffer.allocate(idBytes.size + 1 + 4 + 8 + 4 + headerBytes.size)
            .order(ByteOrder.BIG_ENDIAN)
        buf.put(idBytes)
        buf.put(0.toByte())
        buf.putInt(chunkIndex)
        buf.putLong(plaintextLength)
        buf.putInt(chunkSize)
        buf.put(headerBytes)
        return buf.array()
    }

    private fun readFullyExact(input: InputStream, buffer: ByteArray, length: Int) {
        var offset = 0
        while (offset < length) {
            val read = input.read(buffer, offset, length - offset)
            if (read == -1) {
                throw MediaException.CorruptFile("Unexpected end of input stream")
            }
            offset += read
        }
    }

    /**
     * Best-effort zero-overwrite followed by fsync and delete.
     * Note: flash storage controllers with wear leveling may retain old blocks briefly.
     */
    fun overwriteAndDelete(file: File) {
        if (!file.exists() || file.isDirectory) return
        try {
            val zeros = ByteArray(65_536)
            RandomAccessFile(file, "rw").use { raf ->
                var remaining = raf.length()
                raf.seek(0L)
                while (remaining > 0L) {
                    val toWrite = minOf(zeros.size.toLong(), remaining).toInt()
                    raf.write(zeros, 0, toWrite)
                    remaining -= toWrite.toLong()
                }
                raf.fd.sync()
            }
        } catch (_: IOException) {
            // Best effort overwrite; always proceed to delete below.
        } finally {
            file.delete()
        }
    }

    internal fun ByteArray.toHexLower(): String {
        val chars = "0123456789abcdef"
        val out = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            out[i * 2] = chars[v ushr 4]
            out[i * 2 + 1] = chars[v and 0x0F]
        }
        return String(out)
    }
}

class EncryptedMediaReader(
    file: File,
    key: ByteArray,
    private val bindingId: String
) : Closeable {
    private val keyCopy: ByteArray
    private val secretKey: SecretKeySpec
    private val raf: RandomAccessFile
    val header: EncryptedMediaFile.Header

    private var closed = false
    private val chunkCache = object : LinkedHashMap<Int, ByteArray>(MAX_CACHED_CHUNKS + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ByteArray>?): Boolean {
            if (size > MAX_CACHED_CHUNKS) {
                eldest?.value?.fill(0)
                return true
            }
            return false
        }
    }

    internal val cachedChunkCount: Int
        @Synchronized get() = chunkCache.size

    val size: Long
        get() = header.plaintextLength

    init {
        if (key.size != EncryptedMediaFile.KEY_BYTES) {
            throw IllegalArgumentException("Media key must be 32 bytes")
        }
        if (bindingId.isEmpty()) {
            throw IllegalArgumentException("Binding id must not be empty")
        }
        if (!file.exists() || !file.isFile) {
            throw MediaException.MissingFile("Missing media file")
        }
        keyCopy = key.copyOf()
        secretKey = SecretKeySpec(keyCopy, "AES")
        var opened: RandomAccessFile? = null
        try {
            opened = RandomAccessFile(file, "r")
            val actualLength = opened.length()
            if (actualLength < EncryptedMediaFile.HEADER_SIZE.toLong()) {
                throw MediaException.CorruptFile("Media file is truncated")
            }
            val rawHeader = ByteArray(EncryptedMediaFile.HEADER_SIZE)
            opened.readFully(rawHeader)
            val parsed = EncryptedMediaFile.parseHeader(rawHeader)
            if (actualLength != parsed.expectedFileSize) {
                throw MediaException.CorruptFile("Media file size mismatch")
            }
            header = parsed
            raf = opened
        } catch (e: MediaException) {
            keyCopy.fill(0)
            runCatching { opened?.close() }
            throw e
        } catch (e: IOException) {
            keyCopy.fill(0)
            runCatching { opened?.close() }
            throw MediaException.IoError("Failed to open media file", e)
        }
    }

    @Synchronized
    fun readAt(position: Long, buffer: ByteArray, offset: Int, requestedSize: Int): Int {
        check(!closed) { "Reader is closed" }
        require(position >= 0L) { "Position must be non-negative" }
        require(requestedSize >= 0) { "Size must be non-negative" }
        require(offset >= 0 && offset + requestedSize <= buffer.size) { "Buffer bounds out of range" }

        if (position >= header.plaintextLength) return -1
        if (requestedSize == 0) return 0

        val totalToRead = minOf(requestedSize.toLong(), header.plaintextLength - position).toInt()
        var currentPos = position
        var destOffset = offset
        var remaining = totalToRead

        while (remaining > 0) {
            val chunkIndex = (currentPos / header.chunkSize.toLong()).toInt()
            val offsetInChunk = (currentPos % header.chunkSize.toLong()).toInt()
            val chunkPlain = loadChunkLocked(chunkIndex)
            val available = chunkPlain.size - offsetInChunk
            val copyLen = minOf(remaining, available)
            System.arraycopy(chunkPlain, offsetInChunk, buffer, destOffset, copyLen)
            currentPos += copyLen.toLong()
            destOffset += copyLen
            remaining -= copyLen
        }
        return totalToRead
    }

    private fun loadChunkLocked(chunkIndex: Int): ByteArray {
        val existing = chunkCache[chunkIndex]
        if (existing != null) {
            return existing
        }

        val chunkStartPlain = chunkIndex.toLong() * header.chunkSize.toLong()
        val expectedPlainLen = minOf(header.chunkSize.toLong(), header.plaintextLength - chunkStartPlain).toInt()
        val cipherLen = expectedPlainLen + EncryptedMediaFile.GCM_TAG_BYTES
        val stride = header.chunkSize.toLong() + EncryptedMediaFile.GCM_TAG_BYTES.toLong()
        val fileOffset = EncryptedMediaFile.HEADER_SIZE.toLong() + chunkIndex.toLong() * stride

        val cipherBytes = ByteArray(cipherLen)
        try {
            raf.seek(fileOffset)
            raf.readFully(cipherBytes)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val nonce = EncryptedMediaFile.buildNonce(header.noncePrefix, chunkIndex)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(EncryptedMediaFile.GCM_TAG_BITS, nonce))
            cipher.updateAAD(
                EncryptedMediaFile.buildAad(
                    bindingId = bindingId,
                    chunkIndex = chunkIndex,
                    plaintextLength = header.plaintextLength,
                    chunkSize = header.chunkSize,
                    headerBytes = header.rawBytes
                )
            )
            val plain = cipher.doFinal(cipherBytes)
            if (plain.size != expectedPlainLen) {
                plain.fill(0)
                throw MediaException.CorruptFile("Decrypted chunk length mismatch")
            }
            chunkCache[chunkIndex] = plain
            return plain
        } catch (e: MediaException) {
            throw e
        } catch (e: GeneralSecurityException) {
            throw MediaException.CorruptFile("Media authentication failed at chunk $chunkIndex", e)
        } catch (e: IOException) {
            throw MediaException.IoError("Failed reading media chunk $chunkIndex", e)
        } finally {
            cipherBytes.fill(0)
        }
    }

    fun readAllBytes(): ByteArray {
        val length = header.plaintextLength
        require(length <= Int.MAX_VALUE.toLong()) { "File too large to read into byte array" }
        val out = ByteArray(length.toInt())
        if (out.isNotEmpty()) {
            var pos = 0
            while (pos < out.size) {
                val read = readAt(pos.toLong(), out, pos, out.size - pos)
                if (read <= 0) {
                    throw MediaException.CorruptFile("Unexpected EOF reading media")
                }
                pos += read
            }
        }
        return out
    }

    fun openInputStream(closeReaderOnClose: Boolean = false): InputStream {
        return object : InputStream() {
            private var pos = 0L
            private val single = ByteArray(1)

            override fun read(): Int {
                val count = read(single, 0, 1)
                return if (count == -1) -1 else (single[0].toInt() and 0xFF)
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                return try {
                    val count = readAt(pos, b, off, len)
                    if (count > 0) pos += count.toLong()
                    count
                } catch (e: MediaException) {
                    throw IOException(e.message, e)
                }
            }

            override fun close() {
                if (closeReaderOnClose) {
                    this@EncryptedMediaReader.close()
                }
            }
        }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        chunkCache.values.forEach { it.fill(0) }
        chunkCache.clear()
        keyCopy.fill(0)
        runCatching { raf.close() }
    }

    companion object {
        const val MAX_CACHED_CHUNKS = 8
    }
}
