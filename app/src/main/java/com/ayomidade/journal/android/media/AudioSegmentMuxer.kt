package com.ayomidade.journal.android.media

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * Joins one or more M4A audio segments into a single M4A file without re-encoding.
 * Returns the joined audio duration in milliseconds.
 */
interface SegmentJoiner {
    fun joinSegments(segments: List<File>, outputFile: File): Long
}

class MediaMuxerSegmentJoiner : SegmentJoiner {

    override fun joinSegments(segments: List<File>, outputFile: File): Long {
        val valid = segments.filter { it.isFile && it.length() > 0L }
        require(valid.isNotEmpty()) { "No non-empty audio segments to join" }

        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) {
            EncryptedMediaFile.overwriteAndDelete(outputFile)
        }

        if (valid.size == 1) {
            val single = valid.first()
            copyStream(single, outputFile)
            return readDurationMs(outputFile).coerceAtLeast(1L)
        }

        var muxer: MediaMuxer? = null
        var muxerStarted = false
        val buffer = ByteBuffer.allocate(COPY_BUFFER_BYTES)
        val bufferInfo = MediaCodec.BufferInfo()
        var trackIndex = -1
        var cumulativeOffsetUs = 0L

        try {
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            for ((segmentIdx, segmentFile) in valid.withIndex()) {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(segmentFile.absolutePath)
                    val audioTrackIdx = findAudioTrackIndex(extractor)
                        ?: throw MediaException.IoError("Missing audio track in segment $segmentIdx")
                    extractor.selectTrack(audioTrackIdx)
                    val format = extractor.getTrackFormat(audioTrackIdx)

                    if (trackIndex == -1) {
                        trackIndex = muxer.addTrack(format)
                        muxer.start()
                        muxerStarted = true
                    }

                    val declaredDurationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                    var lastSamplePtsUs = 0L
                    var lastSampleDeltaUs = DEFAULT_AAC_FRAME_US
                    var previousPtsUs = -1L

                    while (true) {
                        buffer.clear()
                        val sampleSize = extractor.readSampleData(buffer, 0)
                        if (sampleSize < 0) break

                        val sampleTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                        if (previousPtsUs >= 0L && sampleTimeUs > previousPtsUs) {
                            lastSampleDeltaUs = (sampleTimeUs - previousPtsUs).coerceIn(1_000L, 1_000_000L)
                        }
                        previousPtsUs = sampleTimeUs
                        lastSamplePtsUs = maxOf(lastSamplePtsUs, sampleTimeUs)

                        bufferInfo.offset = 0
                        bufferInfo.size = sampleSize
                        bufferInfo.presentationTimeUs = cumulativeOffsetUs + sampleTimeUs
                        bufferInfo.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }
                        muxer.writeSampleData(trackIndex, buffer, bufferInfo)

                        extractor.advance()
                    }

                    val segmentSpanUs = maxOf(declaredDurationUs, lastSamplePtsUs + lastSampleDeltaUs)
                    cumulativeOffsetUs += segmentSpanUs
                } finally {
                    runCatching { extractor.release() }
                }
            }

            if (muxerStarted) {
                muxer.stop()
                muxerStarted = false
            }
            if (!outputFile.isFile || outputFile.length() <= 0L) {
                throw MediaException.IoError("Joined audio file is empty")
            }
            return (cumulativeOffsetUs / 1_000L).coerceAtLeast(1L)
        } catch (e: Throwable) {
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            if (outputFile.exists()) {
                EncryptedMediaFile.overwriteAndDelete(outputFile)
            }
            throw e
        } finally {
            runCatching { muxer?.release() }
        }
    }

    private fun findAudioTrackIndex(extractor: MediaExtractor): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) return i
        }
        return null
    }

    private fun readDurationMs(file: File): Long {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            val idx = findAudioTrackIndex(extractor) ?: return 0L
            val format = extractor.getTrackFormat(idx)
            if (format.containsKey(MediaFormat.KEY_DURATION)) {
                (format.getLong(MediaFormat.KEY_DURATION) / 1_000L).coerceAtLeast(0L)
            } else {
                0L
            }
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun copyStream(src: File, dst: File) {
        val buf = ByteArray(65_536)
        FileInputStream(src).use { input ->
            FileOutputStream(dst).use { output ->
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    output.write(buf, 0, n)
                }
                output.flush()
                output.fd.sync()
            }
        }
    }

    companion object {
        private const val COPY_BUFFER_BYTES = 256 * 1024
        // At 16 kHz AAC-LC (1024 samples per frame), one frame lasts 64 ms.
        private const val DEFAULT_AAC_FRAME_US = 64_000L
    }
}
