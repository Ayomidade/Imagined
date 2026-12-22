package com.ayomidade.journal.android.export

import com.ayomidade.journal.android.model.Mood
import java.io.BufferedOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Streams journal entries and their decrypted attachments directly into a UTF-8 ZIP archive
 * containing one Markdown file per entry, relative media/ links, and an index.md overview.
 */
object MarkdownExporter {

    private const val STREAM_BUFFER_SIZE = 65_536
    private const val MAX_SLUG_LENGTH = 48

    private data class IndexRow(
        val entryDate: String,
        val title: String,
        val moodLabel: String,
        val fileName: String,
    )

    internal suspend fun writeZip(
        output: OutputStream,
        totalEntries: Int,
        forEachEntry: suspend (consumer: suspend (ExportEntryBundle) -> Unit) -> Unit,
        mediaExists: (String) -> Boolean,
        openMedia: (String) -> InputStream,
        onProgress: (ExportProgress) -> Unit,
        checkCancelled: () -> Unit,
    ): ExportOutcome {
        val usedFileNames = HashSet<String>(totalEntries.coerceAtLeast(16) * 2)
        val writtenMedia = HashSet<String>()
        val indexRows = ArrayList<IndexRow>(totalEntries.coerceAtLeast(16))
        val copyBuffer = ByteArray(STREAM_BUFFER_SIZE)
        var processedEntries = 0
        var copiedAttachments = 0

        try {
            BufferedOutputStream(output, STREAM_BUFFER_SIZE).use { buffered ->
                ZipOutputStream(buffered, Charsets.UTF_8).use { zip ->
                    forEachEntry { entry ->
                        checkCancelled()
                        val fileName = uniqueEntryFileName(entry.entryDate, entry.title, usedFileNames)
                        val displayTitle = entry.title.ifBlank { "Untitled" }
                        val moodText = moodLabel(Mood.fromValue(entry.moodValue))

                        val mediaToCopy = mutableListOf<Pair<ExportAttachmentItem, String>>()
                        val markdown = buildEntryMarkdown(
                            entry = entry,
                            displayTitle = displayTitle,
                            moodText = moodText,
                            mediaExists = mediaExists,
                            onMediaReferenced = { att, relativePath ->
                                mediaToCopy.add(att to relativePath)
                            },
                        )

                        zip.setLevel(Deflater.DEFAULT_COMPRESSION)
                        zip.putNextEntry(ZipEntry(fileName))
                        zip.write(markdown.toByteArray(Charsets.UTF_8))
                        zip.closeEntry()

                        for ((att, relativePath) in mediaToCopy) {
                            checkCancelled()
                            if (writtenMedia.add(relativePath)) {
                                // JPEG and M4A are already compressed; store uncompressed to save CPU and RAM.
                                zip.setLevel(Deflater.NO_COMPRESSION)
                                zip.putNextEntry(ZipEntry(relativePath))
                                openMedia(att.uuid).use { input ->
                                    while (true) {
                                        checkCancelled()
                                        val read = input.read(copyBuffer)
                                        if (read <= 0) break
                                        zip.write(copyBuffer, 0, read)
                                    }
                                }
                                zip.closeEntry()
                                copiedAttachments++
                            }
                        }

                        indexRows.add(
                            IndexRow(
                                entryDate = entry.entryDate,
                                title = displayTitle,
                                moodLabel = moodText,
                                fileName = fileName,
                            ),
                        )
                        processedEntries++
                        onProgress(
                            ExportProgress(
                                stage = ExportStage.WRITING_ENTRIES,
                                processed = processedEntries,
                                total = totalEntries,
                            ),
                        )
                    }

                    checkCancelled()
                    onProgress(ExportProgress(stage = ExportStage.FINALIZING, processed = processedEntries, total = totalEntries))
                    val indexContent = buildIndexMarkdown(indexRows)
                    zip.setLevel(Deflater.DEFAULT_COMPRESSION)
                    zip.putNextEntry(ZipEntry("index.md"))
                    zip.write(indexContent.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                    zip.finish()
                }
            }
        } finally {
            copyBuffer.fill(0)
        }

        return ExportOutcome(
            entryCount = processedEntries,
            attachmentCount = copiedAttachments,
            format = ExportFormat.MARKDOWN,
        )
    }

    private fun buildEntryMarkdown(
        entry: ExportEntryBundle,
        displayTitle: String,
        moodText: String,
        mediaExists: (String) -> Boolean,
        onMediaReferenced: (ExportAttachmentItem, String) -> Unit,
    ): String = buildString {
        appendLine("---")
        append("date: ").appendLine(escapeYamlString(entry.entryDate))
        append("mood: ").appendLine(escapeYamlString(moodText))
        if (entry.tags.isEmpty()) {
            appendLine("tags: []")
        } else {
            appendLine("tags:")
            for (tag in entry.tags) {
                append("  - ").appendLine(escapeYamlString(tag))
            }
        }
        appendLine("---")
        appendLine()
        append("# ").appendLine(displayTitle.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' '))
        appendLine()
        if (entry.body.isNotEmpty()) {
            appendLine(entry.body)
            appendLine()
        }
        if (entry.attachments.isNotEmpty()) {
            for (att in entry.attachments) {
                if (!mediaExists(att.uuid)) {
                    appendLine("*(Attachment missing)*")
                    appendLine()
                    continue
                }
                if (att.isPhoto) {
                    val rel = "media/${att.uuid}.jpg"
                    onMediaReferenced(att, rel)
                    append("![Photo](").append(escapeMarkdownLinkTarget(rel)).appendLine(")")
                    appendLine()
                } else if (att.isAudio) {
                    val rel = "media/${att.uuid}.m4a"
                    val label = "Voice note, ${formatVoiceNoteDuration(att.durationMs)}"
                    onMediaReferenced(att, rel)
                    append("[").append(escapeMarkdownInline(label)).append("](")
                        .append(escapeMarkdownLinkTarget(rel)).appendLine(")")
                    appendLine()
                }
            }
        }
    }

    private fun buildIndexMarkdown(rows: List<IndexRow>): String = buildString {
        appendLine("# Velora Journal Export")
        appendLine()
        if (rows.isEmpty()) {
            appendLine("No entries.")
            return@buildString
        }
        append("Entries: ").appendLine(rows.size)
        appendLine()
        for (row in rows) {
            append("- ")
            append(row.entryDate)
            append(" - [")
            append(escapeMarkdownInline(row.title.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')))
            append("](")
            append(escapeMarkdownLinkTarget(row.fileName))
            append(") (")
            append(row.moodLabel)
            appendLine(")")
        }
    }

    fun escapeYamlString(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> {
                    if (ch.code < 0x20 || ch.code == 0x7F) {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    fun escapeMarkdownLinkTarget(path: String): String {
        return path.split('/').joinToString("/") { segment ->
            val sb = StringBuilder(segment.length)
            for (ch in segment) {
                val safe = (ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9') ||
                    ch == '-' || ch == '_' || ch == '.' || ch == '~'
                if (safe) {
                    sb.append(ch)
                } else {
                    val encoded = URLEncoder.encode(ch.toString(), "UTF-8").replace("+", "%20")
                    sb.append(encoded)
                }
            }
            sb.toString()
        }
    }

    fun escapeMarkdownInline(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                '\\', '[', ']', '(', ')', '*', '_', '`', '<', '>' -> {
                    sb.append('\\').append(ch)
                }
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun slugify(title: String, maxLength: Int = MAX_SLUG_LENGTH): String {
        val lower = title.trim().lowercase(Locale.ROOT)
        val sb = StringBuilder(lower.length.coerceAtMost(maxLength))
        var prevDash = false
        for (ch in lower) {
            if ((ch in 'a'..'z') || (ch in '0'..'9')) {
                sb.append(ch)
                prevDash = false
            } else if (sb.isNotEmpty() && !prevDash) {
                sb.append('-')
                prevDash = true
            }
            if (sb.length >= maxLength) break
        }
        return sb.toString().trim('-').ifEmpty { "entry" }
    }

    fun uniqueEntryFileName(entryDate: String, title: String, usedNames: MutableSet<String>): String {
        val safeDate = entryDate.filter { it.isDigit() || it == '-' }.ifEmpty { "0000-00-00" }
        val base = "$safeDate-${slugify(title)}"
        var candidate = "$base.md"
        var suffix = 2
        while (!usedNames.add(candidate) || candidate.equals("index.md", ignoreCase = true)) {
            candidate = "$base-$suffix.md"
            suffix++
        }
        return candidate
    }

    fun formatVoiceNoteDuration(durationMs: Long?): String {
        val totalSeconds = ((durationMs ?: 0L).coerceAtLeast(0L) + 500L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    }

    fun moodLabel(mood: Mood): String = when (mood) {
        Mood.ROUGH -> "Rough"
        Mood.LOW -> "Low"
        Mood.STEADY -> "Steady"
        Mood.GOOD -> "Good"
        Mood.BRIGHT -> "Bright"
    }
}
