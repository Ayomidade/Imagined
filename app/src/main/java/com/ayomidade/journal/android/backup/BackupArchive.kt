package com.ayomidade.journal.android.backup

import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.letters.EntryKind
import com.ayomidade.journal.android.letters.LetterConstants
import com.ayomidade.journal.android.media.MediaLimits
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.media.ProfilePictureProcessor
import com.ayomidade.journal.android.model.AttachmentType
import com.ayomidade.journal.android.model.CalendarDate
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Reads and writes the encrypted ZIP payload containing manifest.json, data.json, and an
 * attachments/ directory (containing attachments/<uuid> files in format v2). Streams directly
 * without writing plaintext to disk and guards against Zip Slip, oversized entries, SHA-256
 * mismatches, and count or reference mismatches.
 */
object BackupArchive {
    const val MANIFEST_ENTRY = "manifest.json"
    const val DATA_ENTRY = "data.json"
    const val ATTACHMENTS_DIR = "attachments/"
    const val PROFILE_PICTURE_ENTRY = "profile_picture.bin"

    private const val MAX_MANIFEST_BYTES = 16L * 1024L * 1024L
    private const val MAX_DATA_BYTES = 268_435_456L
    private const val MAX_ATTACHMENTS = 100_000
    private const val MAX_TEMPLATES = 10_000
    private const val MAX_TEMPLATE_NAME_LENGTH = 200
    private const val STREAM_BUFFER_SIZE = 65_536
    private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")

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
        includeAttachmentFiles: Boolean = true,
        openAttachmentStream: ((uuid: String) -> InputStream)? = null,
        openProfilePictureStream: (() -> InputStream)? = null,
        onBytesWritten: (Int) -> Unit = {},
        checkCancelled: () -> Unit = {},
    ) {
        ZipOutputStream(output).use { zos ->
            checkCancelled()
            zos.putNextEntry(ZipEntry(MANIFEST_ENTRY))
            json.encodeToStream(BackupManifest.serializer(), manifest, zos)
            zos.closeEntry()

            checkCancelled()
            zos.putNextEntry(ZipEntry(DATA_ENTRY))
            json.encodeToStream(BackupData.serializer(), data, zos)
            zos.closeEntry()

            checkCancelled()
            zos.putNextEntry(ZipEntry(ATTACHMENTS_DIR))
            zos.closeEntry()

            if (includeAttachmentFiles && manifest.attachments.isNotEmpty()) {
                val opener = openAttachmentStream ?: throw BackupException.MissingMedia()
                // Photos (JPEG) and voice notes (AAC) are already compressed; skip deflate CPU work.
                zos.setLevel(Deflater.NO_COMPRESSION)
                val buffer = ByteArray(STREAM_BUFFER_SIZE)
                try {
                    for (att in manifest.attachments) {
                        checkCancelled()
                        zos.putNextEntry(ZipEntry("$ATTACHMENTS_DIR${att.uuid}"))
                        val digest = MessageDigest.getInstance("SHA-256")
                        var totalRead = 0L
                        opener(att.uuid).use { input ->
                            while (true) {
                                checkCancelled()
                                val n = input.read(buffer)
                                if (n == -1) break
                                totalRead += n.toLong()
                                if (totalRead > att.byteSize) {
                                    throw BackupException.CorruptFile()
                                }
                                digest.update(buffer, 0, n)
                                zos.write(buffer, 0, n)
                                onBytesWritten(n)
                            }
                        }
                        if (totalRead != att.byteSize) {
                            throw BackupException.CorruptFile()
                        }
                        val actualSha = digest.digest().toHexLower()
                        if (!actualSha.equals(att.sha256, ignoreCase = true)) {
                            throw BackupException.CorruptFile()
                        }
                        zos.closeEntry()
                    }
                } finally {
                    buffer.fill(0)
                }
            }

            if (includeAttachmentFiles && manifest.profilePicture != null) {
                val picMeta = manifest.profilePicture
                val opener = openProfilePictureStream ?: throw BackupException.MissingMedia()
                zos.setLevel(Deflater.NO_COMPRESSION)
                val buffer = ByteArray(STREAM_BUFFER_SIZE)
                try {
                    checkCancelled()
                    zos.putNextEntry(ZipEntry(PROFILE_PICTURE_ENTRY))
                    val digest = MessageDigest.getInstance("SHA-256")
                    var totalRead = 0L
                    opener().use { input ->
                        while (true) {
                            checkCancelled()
                            val n = input.read(buffer)
                            if (n == -1) break
                            totalRead += n.toLong()
                            if (totalRead > picMeta.byteSize) {
                                throw BackupException.CorruptFile()
                            }
                            digest.update(buffer, 0, n)
                            zos.write(buffer, 0, n)
                            onBytesWritten(n)
                        }
                    }
                    if (totalRead != picMeta.byteSize) {
                        throw BackupException.CorruptFile()
                    }
                    val actualSha = digest.digest().toHexLower()
                    if (!actualSha.equals(picMeta.sha256, ignoreCase = true)) {
                        throw BackupException.CorruptFile()
                    }
                    zos.closeEntry()
                } finally {
                    buffer.fill(0)
                }
            }

            zos.finish()
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    fun readAndValidate(
        input: ChunkedGcmInputStream,
        maxSchemaVersion: Int,
        expectAttachmentFiles: Boolean = true,
        onManifestParsed: ((BackupManifest) -> Unit)? = null,
        onAttachmentStream: ((BackupAttachment, InputStream) -> Unit)? = null,
        onProfilePictureStream: ((BackupProfilePicture, InputStream) -> Unit)? = null,
        onBytesRead: (Int) -> Unit = {},
        checkCancelled: () -> Unit = {},
    ): ParsedBackup {
        var manifest: BackupManifest? = null
        var manifestAttachmentsByUuid: Map<String, BackupAttachment>? = null
        var data: BackupData? = null
        var hasAttachmentsDir = false
        val seenAttachmentUuids = HashSet<String>()
        var seenProfilePicture = false

        try {
            val zis = ZipInputStream(input)
            while (true) {
                checkCancelled()
                val entry = zis.nextEntry ?: break
                val name = entry.name
                validateZipEntryName(name)
                when {
                    name == MANIFEST_ENTRY && !entry.isDirectory -> {
                        if (manifest != null) throw BackupException.CorruptFile()
                        val bounded = BoundedNonClosingInputStream(zis, MAX_MANIFEST_BYTES)
                        val parsed = json.decodeFromStream(BackupManifest.serializer(), bounded)
                        bounded.drain()
                        validateManifestHeaderAndAttachments(parsed, maxSchemaVersion)
                        manifest = parsed
                        manifestAttachmentsByUuid = parsed.attachments.associateBy { it.uuid }
                        onManifestParsed?.invoke(parsed)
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
                        if (!expectAttachmentFiles) throw BackupException.CorruptFile()
                        val currentManifest = manifest ?: throw BackupException.CorruptFile()
                        val byUuid = manifestAttachmentsByUuid ?: throw BackupException.CorruptFile()
                        if (currentManifest.formatVersion < 2) throw BackupException.CorruptFile()
                        if (seenAttachmentUuids.size >= MAX_ATTACHMENTS) throw BackupException.CorruptFile()

                        val uuid = name.removePrefix(ATTACHMENTS_DIR)
                        if (uuid.isEmpty() || uuid.contains('/') || !MediaStore.isValidUuid(uuid)) {
                            throw BackupException.CorruptFile()
                        }
                        val meta = byUuid[uuid] ?: throw BackupException.CorruptFile()
                        if (!seenAttachmentUuids.add(uuid)) throw BackupException.CorruptFile()

                        val hashing = HashingBoundedNonClosingInputStream(
                            delegate = zis,
                            maxBytes = meta.byteSize,
                            checkCancelled = checkCancelled,
                            onBytesRead = onBytesRead,
                        )
                        if (onAttachmentStream != null) {
                            onAttachmentStream(meta, hashing)
                            // Drain in case caller did not trigger the final -1 read.
                            hashing.drain()
                        } else {
                            hashing.drain()
                        }
                        if (hashing.bytesRead != meta.byteSize) {
                            throw BackupException.CorruptFile()
                        }
                        if (!hashing.sha256Hex().equals(meta.sha256, ignoreCase = true)) {
                            throw BackupException.CorruptFile()
                        }
                    }
                    name == PROFILE_PICTURE_ENTRY && !entry.isDirectory -> {
                        if (!expectAttachmentFiles) throw BackupException.CorruptFile()
                        val currentManifest = manifest ?: throw BackupException.CorruptFile()
                        if (currentManifest.formatVersion < 6) throw BackupException.CorruptFile()
                        val picMeta = currentManifest.profilePicture ?: throw BackupException.CorruptFile()
                        if (seenProfilePicture) throw BackupException.CorruptFile()
                        seenProfilePicture = true

                        val hashing = HashingBoundedNonClosingInputStream(
                            delegate = zis,
                            maxBytes = picMeta.byteSize,
                            checkCancelled = checkCancelled,
                            onBytesRead = onBytesRead,
                        )
                        if (onProfilePictureStream != null) {
                            onProfilePictureStream(picMeta, hashing)
                            hashing.drain()
                        } else {
                            hashing.drain()
                        }
                        if (hashing.bytesRead != picMeta.byteSize) {
                            throw BackupException.CorruptFile()
                        }
                        if (!hashing.sha256Hex().equals(picMeta.sha256, ignoreCase = true)) {
                            throw BackupException.CorruptFile()
                        }
                    }
                    else -> {
                        throw BackupException.CorruptFile()
                    }
                }
                zis.closeEntry()
            }

            // ZipInputStream stops before the trailing central directory / EOCD bytes.
            // Drain the authenticating stream so the final GCM tag and exact EOF are checked.
            checkCancelled()
            input.drainAndVerifyEof()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw e.findBackupException() ?: BackupException.CorruptFile(e)
        } finally {
            runCatching { input.close() }
        }

        val parsedManifest = manifest ?: throw BackupException.CorruptFile()
        val parsedData = data ?: throw BackupException.CorruptFile()
        if (!hasAttachmentsDir && seenAttachmentUuids.isEmpty()) {
            throw BackupException.CorruptFile()
        }

        return validateParsed(
            manifest = parsedManifest,
            data = parsedData,
            seenAttachmentCount = seenAttachmentUuids.size,
            seenProfilePicture = seenProfilePicture,
            expectAttachmentFiles = expectAttachmentFiles,
        )
    }

    private fun validateManifestHeaderAndAttachments(
        manifest: BackupManifest,
        maxSchemaVersion: Int,
    ) {
        if (manifest.formatVersion <= 0) throw BackupException.CorruptFile()
        if (manifest.formatVersion > BackupCrypto.CURRENT_FORMAT_VERSION) {
            throw BackupException.UnsupportedVersion(manifest.formatVersion)
        }
        if (manifest.schemaVersion <= 0) throw BackupException.CorruptFile()
        if (manifest.schemaVersion > maxSchemaVersion) {
            throw BackupException.UnsupportedVersion(manifest.schemaVersion)
        }
        if (manifest.entryCount < 0 || manifest.tagCount < 0 || manifest.attachmentCount < 0) {
            throw BackupException.CorruptFile()
        }
        if (manifest.attachmentCount > MAX_ATTACHMENTS) {
            throw BackupException.CorruptFile()
        }
        val manifestTemplateCount = manifest.templateCount
        if (manifestTemplateCount != null && (manifestTemplateCount < 0 || manifestTemplateCount > MAX_TEMPLATES)) {
            throw BackupException.CorruptFile()
        }
        if (manifest.formatVersion == 1 &&
            (manifest.attachmentCount != 0 || manifest.attachments.isNotEmpty() || manifest.totalAttachmentBytes != 0L)
        ) {
            throw BackupException.CorruptFile()
        }
        if (manifest.attachmentCount != manifest.attachments.size) {
            throw BackupException.CorruptFile()
        }

        val seenUuids = HashSet<String>(manifest.attachments.size * 2)
        var sumBytes = 0L
        for (att in manifest.attachments) {
            requireValidUuid(att.uuid)
            requireValidUuid(att.entryUuid)
            if (!seenUuids.add(att.uuid)) throw BackupException.CorruptFile()
            if (att.mimeType.isBlank()) throw BackupException.CorruptFile()
            if (!SHA256_REGEX.matches(att.sha256)) throw BackupException.CorruptFile()
            val type = AttachmentType.fromStorageOrNull(att.type) ?: throw BackupException.CorruptFile()
            val maxAllowed = when (type) {
                AttachmentType.PHOTO -> MediaLimits.MAX_PHOTO_BYTES
                AttachmentType.AUDIO -> MediaLimits.MAX_AUDIO_BYTES
            }
            if (att.byteSize <= 0L || att.byteSize > maxAllowed) {
                throw BackupException.CorruptFile()
            }
            if (type == AttachmentType.AUDIO && att.durationMs != null &&
                (att.durationMs < 0L || att.durationMs > MediaLimits.MAX_AUDIO_DURATION_MS)
            ) {
                throw BackupException.CorruptFile()
            }
            if (type == AttachmentType.PHOTO) {
                if ((att.width != null && att.width <= 0) || (att.height != null && att.height <= 0)) {
                    throw BackupException.CorruptFile()
                }
            }
            sumBytes += att.byteSize
        }
        if (sumBytes != manifest.totalAttachmentBytes) {
            throw BackupException.CorruptFile()
        }
        val pic = manifest.profilePicture
        if (pic != null) {
            if (manifest.formatVersion < 6) throw BackupException.CorruptFile()
            if (!ProfilePictureProcessor.isSupportedBackupMime(pic.mimeType)) throw BackupException.CorruptFile()
            if (pic.byteSize <= 0L || pic.byteSize > ProfilePictureProcessor.MAX_ENCODED_BYTES) {
                throw BackupException.CorruptFile()
            }
            if (!SHA256_REGEX.matches(pic.sha256)) throw BackupException.CorruptFile()
        }
    }

    private fun validateParsed(
        manifest: BackupManifest,
        data: BackupData,
        seenAttachmentCount: Int,
        seenProfilePicture: Boolean,
        expectAttachmentFiles: Boolean,
    ): ParsedBackup {
        if (manifest.entryCount != data.entries.size || manifest.tagCount != data.tags.size) {
            throw BackupException.CorruptFile()
        }
        if (expectAttachmentFiles && seenAttachmentCount != manifest.attachmentCount) {
            throw BackupException.CorruptFile()
        }
        if (expectAttachmentFiles && manifest.profilePicture != null && !seenProfilePicture) {
            throw BackupException.CorruptFile()
        }
        if (manifest.templateCount != null && manifest.templateCount != data.templates.size) {
            throw BackupException.CorruptFile()
        }
        if (data.templates.size > MAX_TEMPLATES) {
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
            if (!EntryKind.isValidStorage(entry.kind)) throw BackupException.CorruptFile()
            if (entry.sealedUntil != null) {
                try {
                    CalendarDate.parse(entry.sealedUntil)
                } catch (e: Exception) {
                    throw BackupException.CorruptFile(e)
                }
            }
            if (entry.moodNow != null && entry.moodNow !in 1..5) throw BackupException.CorruptFile()
            if (entry.label != null && entry.label.length > LetterConstants.MAX_LABEL_LENGTH * 2) {
                throw BackupException.CorruptFile()
            }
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

        for (att in manifest.attachments) {
            if (att.entryUuid !in entryUuids) {
                throw BackupException.CorruptFile()
            }
        }

        val templateUuids = HashSet<String>(data.templates.size * 2)
        for (template in data.templates) {
            requireValidUuid(template.uuid)
            if (!templateUuids.add(template.uuid)) throw BackupException.CorruptFile()
            val trimmedName = template.name.trim()
            if (trimmedName.isEmpty() || trimmedName.length > MAX_TEMPLATE_NAME_LENGTH) {
                throw BackupException.CorruptFile()
            }
        }

        data.settings?.let { s ->
            if (s.writingReminderHour != null && s.writingReminderHour !in 0..23) {
                throw BackupException.CorruptFile()
            }
            if (s.writingReminderMinute != null && s.writingReminderMinute !in 0..59) {
                throw BackupException.CorruptFile()
            }
            if (s.writingReminderDays != null && s.writingReminderDays.any { it !in 1..7 }) {
                throw BackupException.CorruptFile()
            }
            if (s.letterNotificationHour != null && s.letterNotificationHour !in 0..23) {
                throw BackupException.CorruptFile()
            }
            if (s.letterNotificationMinute != null && s.letterNotificationMinute !in 0..59) {
                throw BackupException.CorruptFile()
            }
        }

        return ParsedBackup(
            manifest = manifest,
            data = data,
            preview = BackupPreview(
                entryCount = data.entries.size,
                tagCount = data.tags.size,
                attachmentCount = manifest.attachmentCount,
                totalAttachmentBytes = manifest.totalAttachmentBytes,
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

    private fun ByteArray.toHexLower(): String {
        val chars = "0123456789abcdef"
        val out = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            out[i * 2] = chars[v ushr 4]
            out[i * 2 + 1] = chars[v and 0x0F]
        }
        return String(out)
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

    private class HashingBoundedNonClosingInputStream(
        private val delegate: InputStream,
        private val maxBytes: Long,
        private val checkCancelled: () -> Unit,
        private val onBytesRead: (Int) -> Unit,
    ) : InputStream() {
        private val digest = MessageDigest.getInstance("SHA-256")
        var bytesRead: Long = 0L
            private set

        override fun read(): Int {
            checkCancelled()
            val b = delegate.read()
            if (b >= 0) {
                bytesRead++
                if (bytesRead > maxBytes) throw BackupException.CorruptFile()
                digest.update(b.toByte())
                onBytesRead(1)
            }
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            checkCancelled()
            val n = delegate.read(b, off, len)
            if (n > 0) {
                bytesRead += n.toLong()
                if (bytesRead > maxBytes) throw BackupException.CorruptFile()
                digest.update(b, off, n)
                onBytesRead(n)
            }
            return n
        }

        fun drain() {
            val discard = ByteArray(STREAM_BUFFER_SIZE)
            while (read(discard, 0, discard.size) != -1) {
                // Consume remaining bytes and update SHA-256.
            }
        }

        fun sha256Hex(): String = digest.digest().toHexLower()

        override fun close() {
            // Do not close the underlying ZipInputStream between entries.
        }
    }
}
