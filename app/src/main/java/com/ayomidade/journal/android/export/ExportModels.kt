package com.ayomidade.journal.android.export

import com.ayomidade.journal.android.model.CalendarDate
import java.io.IOException

enum class ExportFormat(val extension: String, val mimeType: String) {
    MARKDOWN("zip", "application/zip"),
    PDF("pdf", "application/pdf"),
}

sealed interface ExportScope {
    data object All : ExportScope
    data class SingleEntry(val entryId: Long) : ExportScope
    data class DateRange(val startDate: CalendarDate, val endDate: CalendarDate) : ExportScope
    data class Tag(val tagId: Long, val tagName: String, val normalizedName: String) : ExportScope
}

data class ExportRequest(
    val scope: ExportScope = ExportScope.All,
    val format: ExportFormat = ExportFormat.MARKDOWN,
    val includeHidden: Boolean = false,
)

enum class ExportStage {
    PREPARING,
    WRITING_ENTRIES,
    WRITING_MEDIA,
    FINALIZING,
}

data class ExportProgress(
    val stage: ExportStage,
    val processed: Int = 0,
    val total: Int = 0,
)

data class ExportOutcome(
    val entryCount: Int,
    val attachmentCount: Int,
    val format: ExportFormat,
    val skippedSealedLetters: Int = 0,
)

sealed class ExportException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    class AuthRequired : ExportException("Re-authentication is required before exporting")
    class VaultLocked : ExportException("Private vault is locked")
    class EmptySelection(val skippedSealedLetters: Int = 0) : ExportException("No entries match the selected scope")
    class SealedLetter : ExportException("Sealed letters cannot be exported until opened")
    class InsufficientSpace : ExportException("Not enough free storage space for export")
    class Cancelled : ExportException("Export cancelled")
    class IoError(cause: Throwable? = null) : ExportException("Failed to write export file", cause)
}

internal data class ExportEntryBundle(
    val id: Long,
    val title: String,
    val body: String,
    val moodValue: Int,
    val entryDate: String,
    val tags: List<String>,
    val attachments: List<ExportAttachmentItem>,
)

internal data class ExportAttachmentItem(
    val uuid: String,
    val isPhoto: Boolean,
    val isAudio: Boolean,
    val byteSize: Long,
    val durationMs: Long?,
)
