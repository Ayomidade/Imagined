package com.ayomidade.journal.android.backup

import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.model.CalendarDate
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Reads and writes the encrypted ZIP payload containing manifest.json, data.json, and an
 * attachments/ directory (empty in Phase 2). Streams directly without writing plaintext to disk
 * and guards against Zip Slip, oversized entries, and count/reference mismatches.
 */
object BackupArchive {
    const val MANIFEST_ENTRY = "manifest.json"
    const val DATA_ENTRY = "data.json"
    const val ATTACHMENTS_DIR = "attachments/"

    private const val MAX_MANIFEST_BYTES = 1_048_576L
    private const val MAX_DATA_BYTES = 268_435_456L
    private const val MAX_ATTACHMENTS = 100_000

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    @OptIn(ExperimentalSerializationApi::class)
    fun writeArchive(
        output: OutputStream,
        manifest: BackupManifest,
        data: BackupData,
    ) {
        ZipOutputStream(output).use { zos ->
            zos.putNextEntry(ZipEntry(MANIFEST_ENTRY))
            json.encodeToStream(BackupManifest.serializer(), manifest, zos)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry(DATA_ENTRY))
            json.encodeToStream(BackupData.serializer(), data, zos)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry(ATTACHMENTS_DIR))
            zos.closeEntry()

            zos.finish()
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    fun readAndValidate(
        input: ChunkedGcmInputStream,
        maxSchemaVersion: Int,
    ): ParsedBackup {
        var manifest: BackupManifest? = null
        var data: BackupData? = null
        var hasAttachmentsDir = false
        var attachmentCount = 0

        try {
            val zis = ZipInputStream(input)
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = entry.name
                validateZipEntryName(name)
                when {
                    name == MANIFEST_ENTRY && !entry.isDirectory -> {
                        if (manifest != null) throw BackupException.CorruptFile()
                        val bounded = BoundedNonClosingInputStream(zis, MAX_MANIFEST_BYTES)
                        manifest = json.decodeFromStream(BackupManifest.serializer(), bounded)
                        bounded.drain()
                    }
                    name == DATA_ENTRY && !entry.isDirectory -> {
                        if (data != null) throw BackupException.CorruptFile()
                        val bounded = BoundedNonClosingInputStream(zis, MAX_DATA_BYTES)
                        data = json.decodeFromStream(BackupData.serializer(), bounded)
                        bounded.drain()
                    }
                    name == ATTACHMENTS_DIR && entry.isDirectory -> {
                        hasAttachmentsDir = true
                    }
                    name.startsWith(ATTACHMENTS_DIR) && entry.isDirectory -> {
                        hasAttachmentsDir = true
                    }
                    name.startsWith(ATTACHMENTS_DIR) && !entry.isDirectory -> {
                        attachmentCount++
                        if (attachmentCount > MAX_ATTACHMENTS) throw BackupException.CorruptFile()
                        // Phase 2 backups contain no media files yet; still skip safely.
                        val bounded = BoundedNonClosingInputStream(zis, MAX_DATA_BYTES)
                        bounded.drain()
                    }
                    else -> {
                        throw BackupException.CorruptFile()
                    }
                }
                zis.closeEntry()
            }

            // ZipInputStream stops before the trailing central directory / EOCD bytes.
            // Drain the authenticating stream so the final GCM tag and exact EOF are checked.
            input.drainAndVerifyEof()
        } catch (e: Throwable) {
            throw e.findBackupException() ?: BackupException.CorruptFile(e)
        } finally {
            runCatching { input.close() }
        }

        val parsedManifest = manifest ?: throw BackupException.CorruptFile()
        val parsedData = data ?: throw BackupException.CorruptFile()
        if (!hasAttachmentsDir && attachmentCount == 0) {
            throw BackupException.CorruptFile()
        }

        return validateParsed(parsedManifest, parsedData, attachmentCount, maxSchemaVersion)
    }

    private fun validateParsed(
        manifest: BackupManifest,
        data: BackupData,
        attachmentCount: Int,
        maxSchemaVersion: Int,
    ): ParsedBackup {
        if (manifest.formatVersion <= 0) throw BackupException.CorruptFile()
        if (manifest.formatVersion > BackupCrypto.CURRENT_FORMAT_VERSION) {
            throw BackupException.UnsupportedVersion(manifest.formatVersion)
        }
        if (manifest.schemaVersion <= 0) throw BackupException.CorruptFile()
        if (manifest.schemaVersion > maxSchemaVersion) {
            throw BackupException.UnsupportedVersion(manifest.schemaVersion)
        }
        if (manifest.entryCount != data.entries.size ||
            manifest.tagCount != data.tags.size ||
            manifest.attachmentCount != attachmentCount ||
            manifest.entryCount < 0 ||
            manifest.tagCount < 0 ||
            manifest.attachmentCount < 0
        ) {
            throw BackupException.CorruptFile()
        }

        val tagUuids = HashSet<String>(data.tags.size * 2)
        val normalizedTagNames = HashSet<String>(data.tags.size * 2)
        for (tag in data.tags) {
            requireValidUuid(tag.uuid)
            if (!tagUuids.add(tag.uuid)) throw BackupException.CorruptFile()
            val clean = JournalRepository.normalizeSingleTag(tag.name)
                ?: throw BackupException.CorruptFile()
            if (!normalizedTagNames.add(clean.lowercase(Locale.ROOT))) {
                throw BackupException.CorruptFile()
            }
        }

        val entryUuids = HashSet<String>(data.entries.size * 2)
        var earliest: CalendarDate? = null
        var latest: CalendarDate? = null
        for (entry in data.entries) {
            requireValidUuid(entry.uuid)
            if (!entryUuids.add(entry.uuid)) throw BackupException.CorruptFile()
            if (entry.mood !in 1..5) throw BackupException.CorruptFile()
            val date = try {
                CalendarDate.parse(entry.entryDate)
            } catch (e: Exception) {
                throw BackupException.CorruptFile(e)
            }
            if (earliest == null || date < earliest) earliest = date
            if (latest == null || date > latest) latest = date
        }

        for (link in data.entryTags) {
            if (link.entryUuid !in entryUuids || link.tagUuid !in tagUuids) {
                throw BackupException.CorruptFile()
            }
        }

        return ParsedBackup(
            manifest = manifest,
            data = data,
            preview = BackupPreview(
                entryCount = data.entries.size,
                tagCount = data.tags.size,
                earliestDate = earliest,
                latestDate = latest,
                createdAt = manifest.createdAt,
            ),
        )
    }

    private fun validateZipEntryName(name: String) {
        if (name.isEmpty() || name.startsWith("/") || name.contains('\\') || name.contains('\u0000')) {
            throw BackupException.CorruptFile()
        }
        val segments = name.split('/')
        if (segments.any { it == ".." }) {
            throw BackupException.CorruptFile()
        }
    }

    private fun requireValidUuid(raw: String) {
        if (raw.isBlank()) throw BackupException.CorruptFile()
        try {
            UUID.fromString(raw)
        } catch (e: IllegalArgumentException) {
            throw BackupException.CorruptFile(e)
        }
    }

    private class BoundedNonClosingInputStream(
        private val delegate: InputStream,
        private val maxBytes: Long,
    ) : InputStream() {
        private var readSoFar = 0L

        override fun read(): Int {
            val b = delegate.read()
            if (b >= 0) {
                readSoFar++
                if (readSoFar > maxBytes) throw BackupException.CorruptFile()
            }
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = delegate.read(b, off, len)
            if (n > 0) {
                readSoFar += n
                if (readSoFar > maxBytes) throw BackupException.CorruptFile()
            }
            return n
        }

        fun drain() {
            val discard = ByteArray(2_048)
            while (read(discard, 0, discard.size) != -1) {
                // Ensure total uncompressed entry size does not exceed maxBytes.
            }
        }

        override fun close() {
            // Do not close the underlying ZipInputStream between entries.
        }
    }
}
