package com.ayomidade.journal.android.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

class EncryptedMediaFileTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val random = SecureRandom()
    private val key = ByteArray(32) { (it * 13 + 7).toByte() }
    private val smallChunk = 4096

    @Test
    fun roundTrip_emptyOneByteExactChunkAndMultiChunk() {
        val sizes = listOf(0, 1, smallChunk - 1, smallChunk, smallChunk + 1, smallChunk * 3 + 517)
        for (size in sizes) {
            val uuid = UUID.randomUUID().toString()
            val plain = ByteArray(size).also(random::nextBytes)
            val file = File(tempFolder.root, "rt_$size.enc")
            val binding = EncryptedMediaFile.mediaBindingId(uuid)

            val sha = EncryptedMediaFile.writeBytes(file, plain, key, binding, chunkSize = smallChunk)
            assertEquals(expectedSha256(plain), sha)
            assertTrue(file.exists())

            EncryptedMediaReader(file, key, binding).use { reader ->
                assertEquals(size.toLong(), reader.size)
                assertArrayEquals(plain, reader.readAllBytes())
            }
        }
    }

    @Test
    fun randomAccess_readsAcrossChunkBoundariesAndEof() {
        val plain = ByteArray(smallChunk * 3 + 123) { (it and 0xFF).toByte() }
        val file = File(tempFolder.root, "seek.enc")
        val binding = EncryptedMediaFile.mediaBindingId(UUID.randomUUID().toString())
        EncryptedMediaFile.writeBytes(file, plain, key, binding, chunkSize = smallChunk)

        EncryptedMediaReader(file, key, binding).use { reader ->
            val buf = ByteArray(256)
            // Read straddling chunk 0 -> 1 boundary.
            val read1 = reader.readAt((smallChunk - 100).toLong(), buf, 0, 200)
            assertEquals(200, read1)
            assertArrayEquals(plain.copyOfRange(smallChunk - 100, smallChunk + 100), buf.copyOf(200))

            // Seek back to start of file (cache miss).
            val read2 = reader.readAt(0L, buf, 0, 64)
            assertEquals(64, read2)
            assertArrayEquals(plain.copyOfRange(0, 64), buf.copyOf(64))

            // Read across chunk 1 -> 2 -> 3 with a larger buffer.
            val wide = ByteArray(smallChunk + 500)
            val start = smallChunk * 2 - 200
            val read3 = reader.readAt(start.toLong(), wide, 0, wide.size)
            assertEquals(plain.size - start, read3)
            assertArrayEquals(plain.copyOfRange(start, plain.size), wide.copyOf(read3))

            // Past EOF returns -1.
            assertEquals(-1, reader.readAt(plain.size.toLong(), buf, 0, 10))
            assertEquals(-1, reader.readAt(plain.size.toLong() + 100, buf, 0, 10))
        }
    }

    @Test
    fun tampering_flippedHeaderAndCiphertextBytesFail() {
        val plain = ByteArray(smallChunk * 2 + 50).also(random::nextBytes)
        val file = File(tempFolder.root, "tamper.enc")
        val binding = EncryptedMediaFile.mediaBindingId(UUID.randomUUID().toString())
        EncryptedMediaFile.writeBytes(file, plain, key, binding, chunkSize = smallChunk)

        // Flip a byte in the header.
        val headerTampered = File(tempFolder.root, "tamper_header.enc")
        file.copyTo(headerTampered, overwrite = true)
        flipByte(headerTampered, 12)
        expectCorrupt { EncryptedMediaReader(headerTampered, key, binding).use { it.readAllBytes() } }

        // Flip a byte in the ciphertext of chunk 1.
        val bodyTampered = File(tempFolder.root, "tamper_body.enc")
        file.copyTo(bodyTampered, overwrite = true)
        val chunk1Offset = EncryptedMediaFile.HEADER_SIZE + smallChunk + EncryptedMediaFile.GCM_TAG_BYTES + 10
        flipByte(bodyTampered, chunk1Offset)
        expectCorrupt { EncryptedMediaReader(bodyTampered, key, binding).use { it.readAllBytes() } }
    }

    @Test
    fun tampering_truncationAndTrailingByteFail() {
        val plain = ByteArray(smallChunk + 100).also(random::nextBytes)
        val file = File(tempFolder.root, "len.enc")
        val binding = EncryptedMediaFile.mediaBindingId(UUID.randomUUID().toString())
        EncryptedMediaFile.writeBytes(file, plain, key, binding, chunkSize = smallChunk)

        val truncated = File(tempFolder.root, "len_trunc.enc")
        file.copyTo(truncated, overwrite = true)
        RandomAccessFile(truncated, "rw").use { it.setLength(truncated.length() - 1) }
        expectCorrupt { EncryptedMediaReader(truncated, key, binding).close() }

        val extended = File(tempFolder.root, "len_ext.enc")
        file.copyTo(extended, overwrite = true)
        extended.appendBytes(byteArrayOf(0x42))
        expectCorrupt { EncryptedMediaReader(extended, key, binding).close() }
    }

    @Test
    fun tampering_swappedChunksWithinFileFail() {
        val plain = ByteArray(smallChunk * 2).also(random::nextBytes)
        val file = File(tempFolder.root, "swap_inner.enc")
        val binding = EncryptedMediaFile.mediaBindingId(UUID.randomUUID().toString())
        EncryptedMediaFile.writeBytes(file, plain, key, binding, chunkSize = smallChunk)

        val bytes = file.readBytes()
        val stride = smallChunk + EncryptedMediaFile.GCM_TAG_BYTES
        val start0 = EncryptedMediaFile.HEADER_SIZE
        val start1 = start0 + stride
        val chunk0 = bytes.copyOfRange(start0, start0 + stride)
        val chunk1 = bytes.copyOfRange(start1, start1 + stride)
        System.arraycopy(chunk1, 0, bytes, start0, stride)
        System.arraycopy(chunk0, 0, bytes, start1, stride)
        file.writeBytes(bytes)

        expectCorrupt { EncryptedMediaReader(file, key, binding).use { it.readAllBytes() } }
    }

    @Test
    fun tampering_swappedFileBetweenUuidsAndThumbVsMediaBindingFail() {
        val plain = ByteArray(smallChunk + 42).also(random::nextBytes)
        val uuidA = UUID.randomUUID().toString()
        val uuidB = UUID.randomUUID().toString()
        val fileA = File(tempFolder.root, "file_a.enc")
        val fileB = File(tempFolder.root, "file_b.enc")
        EncryptedMediaFile.writeBytes(fileA, plain, key, EncryptedMediaFile.mediaBindingId(uuidA), smallChunk)
        EncryptedMediaFile.writeBytes(fileB, plain, key, EncryptedMediaFile.mediaBindingId(uuidB), smallChunk)

        // Reading fileA under uuidB fails AAD verification.
        expectCorrupt {
            EncryptedMediaReader(fileA, key, EncryptedMediaFile.mediaBindingId(uuidB)).use { it.readAllBytes() }
        }

        // Swapping raw chunk 0 from fileB into fileA fails.
        val bytesA = fileA.readBytes()
        val bytesB = fileB.readBytes()
        val stride = smallChunk + EncryptedMediaFile.GCM_TAG_BYTES
        System.arraycopy(bytesB, EncryptedMediaFile.HEADER_SIZE, bytesA, EncryptedMediaFile.HEADER_SIZE, stride)
        fileA.writeBytes(bytesA)
        expectCorrupt {
            EncryptedMediaReader(fileA, key, EncryptedMediaFile.mediaBindingId(uuidA)).use { it.readAllBytes() }
        }

        // Thumbnail binding cannot decrypt a media file.
        expectCorrupt {
            EncryptedMediaReader(fileB, key, EncryptedMediaFile.thumbnailBindingId(uuidB)).use { it.readAllBytes() }
        }
    }

    @Test
    fun overwriteAndDelete_removesFile() {
        val file = File(tempFolder.root, "secret.tmp")
        file.writeBytes("sensitive plaintext".toByteArray())
        assertTrue(file.exists())

        EncryptedMediaFile.overwriteAndDelete(file)
        assertFalse(file.exists())
    }

    private fun flipByte(file: File, index: Int) {
        val bytes = file.readBytes()
        bytes[index] = (bytes[index].toInt() xor 0xFF).toByte()
        file.writeBytes(bytes)
    }

    private fun expectCorrupt(block: () -> Unit) {
        try {
            block()
            fail("Expected MediaException.CorruptFile")
        } catch (_: MediaException.CorruptFile) {
            // Expected.
        }
    }

    private fun expectedSha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
