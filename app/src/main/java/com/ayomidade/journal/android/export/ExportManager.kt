package com.ayomidade.journal.android.export

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.SearchQueryBuilder
import com.ayomidade.journal.android.letters.LetterStatusEvaluator
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.model.AttachmentType
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.EntryVisibilityFilter
import com.ayomidade.journal.android.model.SearchCursor
import com.ayomidade.journal.android.model.SearchFilters
import com.ayomidade.journal.android.model.SearchSort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.coroutines.coroutineContext

/**
 * Coordinates unencrypted Markdown ZIP and PDF exports with defensive re-authentication,
 * vault-lock enforcement, free-space checks, streaming pagination, and cleanup on cancel/error.
 */
class ExportManager(
    context: Context,
    private val database: JournalDatabase,
    private val mediaStore: MediaStore,
    private val isVaultUnlocked: () -> Boolean,
    private val todayProvider: () -> CalendarDate = CalendarDate::today,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val freeSpaceProvider: (() -> Long)? = null,
) {
    private val appContext = context.applicationContext
    private val entryDao = database.entryDao()
    private val attachmentDao = database.attachmentDao()

    fun suggestedFileName(request: ExportRequest): String {
        val date = todayProvider().toIsoString()
        val ext = request.format.extension
        return when (request.scope) {
            ExportScope.All -> "velora-export-$date.$ext"
            is ExportScope.SingleEntry -> "velora-entry-$date.$ext"
            is ExportScope.DateRange -> "velora-export-$date.$ext"
            is ExportScope.Tag -> {
                val slug = MarkdownExporter.slugify(request.scope.tagName, maxLength = 24)
                "velora-$slug-$date.$ext"
            }
        }
    }

    suspend fun exportToUri(
        uri: Uri,
        request: ExportRequest,
        reauthVerified: Boolean,
        onProgress: (ExportProgress) -> Unit = {},
    ): ExportOutcome = withContext(ioDispatcher) {
        try {
            exportInternal(
                request = request,
                reauthVerified = reauthVerified,
                openOutput = { openTruncatedOutput(uri) },
                onProgress = onProgress,
            )
        } catch (e: Throwable) {
            runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, uri) }
            throw e
        } finally {
            mediaStore.clearExportTemp()
        }
    }

    suspend fun exportToFile(
        file: File,
        request: ExportRequest,
        reauthVerified: Boolean,
        onProgress: (ExportProgress) -> Unit = {},
    ): ExportOutcome = withContext(ioDispatcher) {
        try {
            exportInternal(
                request = request,
                reauthVerified = reauthVerified,
                openOutput = { FileOutputStream(file, false) },
                onProgress = onProgress,
            )
        } catch (e: Throwable) {
            runCatching { if (file.exists()) file.delete() }
            throw e
        } finally {
            mediaStore.clearExportTemp()
        }
    }

    private suspend fun exportInternal(
        request: ExportRequest,
        reauthVerified: Boolean,
        openOutput: () -> OutputStream,
        onProgress: (ExportProgress) -> Unit,
    ): ExportOutcome {
        if (!reauthVerified) throw ExportException.AuthRequired()
        if (request.includeHidden && !isVaultUnlocked()) throw ExportException.VaultLocked()

        val ctx = coroutineContext
        val checkActive: () -> Unit = {
            ctx.ensureActive()
            if (request.includeHidden && !isVaultUnlocked()) {
                throw ExportException.VaultLocked()
            }
        }

        onProgress(ExportProgress(ExportStage.PREPARING))
        checkActive()

        val plan = buildPlan(request, checkActive)
        if (plan.totalEntries == 0) throw ExportException.EmptySelection(plan.skippedSealedLetters)

        val estimatedBytes = plan.totalEntries.toLong() * 2_048L +
            plan.totalAttachmentBytes +
            SPACE_HEADROOM_BYTES
        val freeSpace = freeSpaceProvider?.invoke() ?: mediaStore.getCacheFreeSpaceBytes()
        if (freeSpace < estimatedBytes) {
            throw ExportException.InsufficientSpace()
        }

        val mediaExists: (String) -> Boolean = { uuid -> mediaStore.mediaFileExists(uuid) }
        val openMedia = { uuid: String -> mediaStore.openMediaInputStream(uuid) }

        return try {
            openOutput().use { out ->
                val outcome = when (request.format) {
                    ExportFormat.MARKDOWN -> MarkdownExporter.writeZip(
                        output = out,
                        totalEntries = plan.totalEntries,
                        forEachEntry = plan.forEachEntry,
                        mediaExists = mediaExists,
                        openMedia = openMedia,
                        onProgress = onProgress,
                        checkCancelled = checkActive,
                    )
                    ExportFormat.PDF -> PdfExporter.writePdf(
                        output = out,
                        totalEntries = plan.totalEntries,
                        earliestDate = plan.earliestDate,
                        latestDate = plan.latestDate,
                        exportDateIso = todayProvider().toIsoString(),
                        forEachEntry = plan.forEachEntry,
                        mediaExists = mediaExists,
                        openMedia = openMedia,
                        onProgress = onProgress,
                        checkCancelled = checkActive,
                    )
                }
                outcome.copy(skippedSealedLetters = plan.skippedSealedLetters)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ExportException) {
            throw e
        } catch (e: Exception) {
            throw ExportException.IoError(e)
        }
    }

    private data class ExportPlan(
        val totalEntries: Int,
        val totalAttachmentBytes: Long,
        val earliestDate: String?,
        val latestDate: String?,
        val skippedSealedLetters: Int,
        val forEachEntry: suspend (suspend (ExportEntryBundle) -> Unit) -> Unit,
    )

    private suspend fun buildPlan(
        request: ExportRequest,
        checkActive: () -> Unit,
    ): ExportPlan {
        val scope = request.scope
        if (scope is ExportScope.SingleEntry) {
            val row = entryDao.getByIdWithTags(scope.entryId)
                ?: return ExportPlan(0, 0L, null, null, 0) {}
            if (LetterStatusEvaluator.isUnopenedLetter(row.entry.kind, row.entry.openedAt)) {
                throw ExportException.SealedLetter()
            }
            if (row.entry.hidden) {
                if (!isVaultUnlocked() || !request.includeHidden) {
                    throw ExportException.VaultLocked()
                }
            }
            val attachments = attachmentDao.getActiveForEntryOnce(row.entry.id).map { it.toExportItem() }
            val bundle = ExportEntryBundle(
                id = row.entry.id,
                title = row.entry.title,
                body = row.entry.body,
                moodValue = row.entry.mood,
                entryDate = row.entry.entryDate,
                tags = row.tags.sortedBy { it.normalizedName }.map { it.name },
                attachments = attachments,
            )
            return ExportPlan(
                totalEntries = 1,
                totalAttachmentBytes = attachments.sumOf { it.byteSize },
                earliestDate = row.entry.entryDate,
                latestDate = row.entry.entryDate,
                skippedSealedLetters = 0,
                forEachEntry = { consumer ->
                    checkActive()
                    consumer(bundle)
                },
            )
        }

        val filters = when (scope) {
            ExportScope.All -> SearchFilters()
            is ExportScope.DateRange -> SearchFilters(startDate = scope.startDate, endDate = scope.endDate)
            is ExportScope.Tag -> SearchFilters(normalizedTags = setOf(scope.normalizedName))
            is ExportScope.SingleEntry -> error("Handled above")
        }
        val visibility = if (request.includeHidden) {
            EntryVisibilityFilter.ALL
        } else {
            EntryVisibilityFilter.VISIBLE_ONLY
        }

        var totalEntries = 0
        var totalAttBytes = 0L
        var earliest: String? = null
        var latest: String? = null

        var scanCursor: SearchCursor? = null
        while (true) {
            checkActive()
            val queries = SearchQueryBuilder.build(
                ftsQuery = null,
                filters = filters,
                sort = SearchSort.OLDEST,
                cursor = scanCursor,
                limitPlusOne = PAGE_SIZE + 1,
                visibility = visibility,
            )
            val rows = entryDao.rawSearchEntries(queries.pageQuery)
            val hasMore = rows.size > PAGE_SIZE
            val page = if (hasMore) rows.take(PAGE_SIZE) else rows
            if (page.isEmpty()) break
            if (earliest == null) earliest = page.first().entryDate
            latest = page.last().entryDate
            totalEntries += page.size
            val ids = page.map { it.id }
            totalAttBytes += attachmentDao.getActiveForEntries(ids).sumOf { it.byteSize }
            if (!hasMore) break
            val last = page.last()
            scanCursor = SearchCursor(last.entryDate, last.createdAt, last.id)
        }

        val iterator: suspend (suspend (ExportEntryBundle) -> Unit) -> Unit = { consumer ->
            var cursor: SearchCursor? = null
            while (true) {
                checkActive()
                val queries = SearchQueryBuilder.build(
                    ftsQuery = null,
                    filters = filters,
                    sort = SearchSort.OLDEST,
                    cursor = cursor,
                    limitPlusOne = PAGE_SIZE + 1,
                    visibility = visibility,
                )
                val rows = entryDao.rawSearchEntries(queries.pageQuery)
                val hasMore = rows.size > PAGE_SIZE
                val page = if (hasMore) rows.take(PAGE_SIZE) else rows
                if (page.isEmpty()) break

                val ids = page.map { it.id }
                val withTagsById = entryDao.getEntriesWithTagsByIds(ids).associateBy { it.entry.id }
                val attsByEntryId = attachmentDao.getActiveForEntries(ids).groupBy { it.entryId }

                for (row in page) {
                    checkActive()
                    val full = withTagsById[row.id] ?: continue
                    // Defensive double-check in case visibility changed mid-export.
                    if (full.entry.hidden && (!request.includeHidden || !isVaultUnlocked())) {
                        throw ExportException.VaultLocked()
                    }
                    val atts = attsByEntryId[row.id].orEmpty().map { it.toExportItem() }
                    consumer(
                        ExportEntryBundle(
                            id = full.entry.id,
                            title = full.entry.title,
                            body = full.entry.body,
                            moodValue = full.entry.mood,
                            entryDate = full.entry.entryDate,
                            tags = full.tags.sortedBy { it.normalizedName }.map { it.name },
                            attachments = atts,
                        ),
                    )
                }

                if (!hasMore) break
                val last = page.last()
                cursor = SearchCursor(last.entryDate, last.createdAt, last.id)
            }
        }

        val skippedSealed = when (scope) {
            ExportScope.All -> entryDao.countUnopenedLetters()
            is ExportScope.DateRange -> entryDao.countUnopenedLettersInDateRange(
                startDate = scope.startDate.toIsoString(),
                endDate = scope.endDate.toIsoString(),
            )
            is ExportScope.Tag -> entryDao.countUnopenedLettersForTag(scope.normalizedName)
            is ExportScope.SingleEntry -> 0
        }

        return ExportPlan(
            totalEntries = totalEntries,
            totalAttachmentBytes = totalAttBytes,
            earliestDate = earliest,
            latestDate = latest,
            skippedSealedLetters = skippedSealed,
            forEachEntry = iterator,
        )
    }

    private fun openTruncatedOutput(uri: Uri): OutputStream {
        val resolver = appContext.contentResolver
        val stream = runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: runCatching { resolver.openOutputStream(uri, "w") }.getOrNull()
            ?: resolver.openOutputStream(uri)
        return stream ?: throw ExportException.IoError()
    }

    private fun com.ayomidade.journal.android.data.local.AttachmentEntity.toExportItem(): ExportAttachmentItem {
        val parsed = AttachmentType.fromStorage(type)
        return ExportAttachmentItem(
            uuid = uuid,
            isPhoto = parsed == AttachmentType.PHOTO,
            isAudio = parsed == AttachmentType.AUDIO,
            byteSize = byteSize,
            durationMs = durationMs,
        )
    }

    companion object {
        private const val PAGE_SIZE = 100
        private const val SPACE_HEADROOM_BYTES = 2L * 1024L * 1024L
    }
}
