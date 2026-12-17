package com.ayomidade.journal.android.media

import android.media.MediaDataSource
import java.io.IOException

/**
 * Streams encrypted audio directly to MediaPlayer without writing plaintext to disk.
 */
class EncryptedMediaDataSource(
    private val reader: EncryptedMediaReader
) : MediaDataSource() {

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        return try {
            reader.readAt(position, buffer, offset, size)
        } catch (e: MediaException) {
            throw IOException(e.message, e)
        } catch (e: IllegalStateException) {
            throw IOException(e.message, e)
        }
    }

    override fun getSize(): Long = reader.size

    override fun close() {
        reader.close()
    }
}
