package com.ayomidade.journal.android.data.local

import androidx.room.withTransaction
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.CalendarDaySummary
import com.ayomidade.journal.android.model.DeletedEntrySnapshot
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.JournalYearMonth
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.SearchCursor
import com.ayomidade.journal.android.model.SearchFilters
import com.ayomidade.journal.android.model.SearchPage
import com.ayomidade.journal.android.model.SearchSort
import com.ayomidade.journal.android.model.TagRenameResult
import com.ayomidade.journal.android.model.TagWithCount
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Locale

class JournalRepository(
    private val database: JournalDatabase,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val onAttachmentsPurged: suspend (List<String>) -> Unit = {},
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val entryDao: EntryDao = database.entryDao()
    private val draftDao: DraftDao = database.draftDao()
    private val attachmentDao: AttachmentDao = database.attachmentDao()

    fun observeEntries(): Flow<List<JournalEntry>> =
        entryDao.observeAllWithTags().map { list -> list.map { it.toDomain() } }

    fun observeEntryCount(): Flow<Int> = entryDao.observeEntryCount()

    fun observeEntry(entryId: Long): Flow<JournalEntry?> =
        entryDao.observeByIdWithTags(entryId).map { it?.toDomain() }

    suspend fun getEntry(entryId: Long): JournalEntry? =
        entryDao.getByIdWithTags(entryId)?.toDomain()

    fun observeAllTagNames(): Flow<List<String>> =
        entryDao.observeAllTags().map { list -> list.map { it.name } }

    fun observeTagsWithCounts(): Flow<List<TagWithCount>> =
        entryDao.observeTagsWithCounts()

    fun observeMonthSummaries(month: JournalYearMonth): Flow<Map<String, CalendarDaySummary>> =
        entryDao.observeMonthSummaries(
            startDate = month.firstDay().toIsoString(),
            endDate = month.lastDay().toIsoString(),
        ).map { list -> list.associateBy { it.entryDate } }

    suspend fun getMonthSummaries(month: JournalYearMonth): Map<String, CalendarDaySummary> =
        withContext(ioDispatcher) {
            entryDao.getMonthSummariesOnce(
                startDate = month.firstDay().toIsoString(),
                endDate = month.lastDay().toIsoString(),
            ).associateBy { it.entryDate }
        }

    fun observeEntriesForDate(date: CalendarDate): Flow<List<JournalEntry>> =
        entryDao.observeEntriesForDate(date.toIsoString()).map { list -> list.map { it.toDomain() } }

    fun observeLatestDraft(): Flow<Draft?> =
        draftDao.observeLatestDraft().map { it?.toDomain() }

    suspend fun getDraft(entryId: Long?): Draft? =
        draftDao.getByKey(Draft.keyFor(entryId))?.toDomain()

    suspend fun saveDraft(
        entryId: Long?,
        title: String,
        body: String,
        mood: Mood,
        entryDate: CalendarDate,
        tags: List<String>,
    ) {
        val cleanedTags = normalizeTagList(tags)
        val draft = DraftEntity(
            key = Draft.keyFor(entryId),
            entryId = entryId,
            title = title,
            body = body,
            mood = mood.value,
            entryDate = entryDate.toIsoString(),
            tagsSerialized = serializeTags(cleanedTags),
            updatedAt = clockMillis(),
        )
        draftDao.upsert(draft)
    }

    suspend fun deleteDraft(entryId: Long?) {
        val key = Draft.keyFor(entryId)
        val uuidsToPurge = database.withTransaction {
            val uuids = attachmentDao.getAllForDraftOnce(key).map { it.uuid }
            attachmentDao.deleteAllForDraft(key)
            draftDao.deleteByKey(key)
            uuids
        }
        if (uuidsToPurge.isNotEmpty()) {
            onAttachmentsPurged(uuidsToPurge)
        }
    }

    suspend fun createEntry(
        title: String,
        body: String,
        mood: Mood,
        entryDate: CalendarDate,
        tags: List<String>,
    ): Long = database.withTransaction {
        val now = clockMillis()
        val trimmedTitle = title.trim()
        val trimmedBody = body.trimEnd()
        val cleanedTags = normalizeTagList(tags)

        val entity = EntryEntity(
            title = trimmedTitle,
            body = trimmedBody,
            mood = mood.value,
            entryDate = entryDate.toIsoString(),
            createdAt = now,
            updatedAt = now,
        )
        val id = entryDao.insertEntry(entity)
        val storedTagNames = replaceTagsInternal(id, cleanedTags)
        syncFtsInternal(id, trimmedTitle, trimmedBody, storedTagNames)
        attachmentDao.transferDraftToEntry(Draft.NEW_ENTRY_KEY, id)
        draftDao.deleteByKey(Draft.NEW_ENTRY_KEY)
        id
    }

    suspend fun updateEntry(
        entryId: Long,
        title: String,
        body: String,
        mood: Mood,
        entryDate: CalendarDate,
        tags: List<String>,
    ) = database.withTransaction {
        val existing = entryDao.getByIdWithTags(entryId) ?: return@withTransaction
        val trimmedTitle = title.trim()
        val trimmedBody = body.trimEnd()
        val cleanedTags = normalizeTagList(tags)

        val updated = existing.entry.copy(
            title = trimmedTitle,
            body = trimmedBody,
            mood = mood.value,
            entryDate = entryDate.toIsoString(),
            updatedAt = clockMillis(),
        )
        entryDao.updateEntry(updated)
        val storedTagNames = replaceTagsInternal(entryId, cleanedTags)
        syncFtsInternal(entryId, trimmedTitle, trimmedBody, storedTagNames)
        attachmentDao.transferDraftToEntry(entryId, entryId)
        draftDao.deleteByKey(entryId)
    }

    suspend fun deleteEntry(entryId: Long): DeletedEntrySnapshot? {
        val (snapshot, draftUuidsToPurge) = database.withTransaction {
            val existing = entryDao.getByIdWithTags(entryId) ?: return@withTransaction (null to emptyList())
            val activeAttachmentUuids = attachmentDao.getActiveForEntryOnce(entryId).map { it.uuid }
            val draftAttachmentUuids = attachmentDao.getAllForDraftOnce(entryId).map { it.uuid }
            val snapshot = DeletedEntrySnapshot(
                id = existing.entry.id,
                uuid = existing.entry.uuid,
                title = existing.entry.title,
                body = existing.entry.body,
                mood = Mood.fromValue(existing.entry.mood),
                entryDate = CalendarDate.parseOrToday(existing.entry.entryDate),
                tags = existing.tags.sortedBy { it.normalizedName }.map { it.name },
                createdAt = existing.entry.createdAt,
                updatedAt = existing.entry.updatedAt,
                attachmentUuids = activeAttachmentUuids,
            )
            if (activeAttachmentUuids.isNotEmpty()) {
                attachmentDao.markPendingDeleteForEntry(entryId, clockMillis())
            }
            attachmentDao.deleteAllForDraft(entryId)
            entryDao.deleteFtsByEntryId(entryId)
            entryDao.deleteEntryById(entryId)
            draftDao.deleteByKey(entryId)
            snapshot to draftAttachmentUuids
        }
        if (draftUuidsToPurge.isNotEmpty()) {
            onAttachmentsPurged(draftUuidsToPurge)
        }
        return snapshot
    }

    suspend fun restoreEntry(snapshot: DeletedEntrySnapshot): Long = database.withTransaction {
        val entity = EntryEntity(
            id = snapshot.id,
            uuid = snapshot.uuid,
            title = snapshot.title,
            body = snapshot.body,
            mood = snapshot.mood.value,
            entryDate = snapshot.entryDate.toIsoString(),
            createdAt = snapshot.createdAt,
            updatedAt = snapshot.updatedAt,
        )
        val id = entryDao.insertEntry(entity)
        val storedTagNames = replaceTagsInternal(id, normalizeTagList(snapshot.tags))
        syncFtsInternal(id, snapshot.title, snapshot.body, storedTagNames)
        if (snapshot.attachmentUuids.isNotEmpty()) {
            attachmentDao.restoreForEntryByUuids(id, snapshot.attachmentUuids)
        }
        id
    }

    suspend fun purgeDeletedEntryAttachments(snapshot: DeletedEntrySnapshot) {
        if (snapshot.attachmentUuids.isEmpty()) return
        val deleted = attachmentDao.deletePendingByUuids(snapshot.attachmentUuids)
        if (deleted > 0) {
            onAttachmentsPurged(snapshot.attachmentUuids)
        }
    }

    /** Full-text search across title, body, and tag names. */
    suspend fun searchEntries(rawQuery: String): List<JournalEntry> {
        val sanitized = buildFtsPrefixQuery(rawQuery) ?: return emptyList()
        return entryDao.searchWithTags(sanitized).map { it.toDomain() }
    }

    /**
     * Filtered, keyset-paginated search executed off the main thread.
     * Fetches pageSize + 1 rows to compute [SearchPage.nextCursor] without a second query.
     */
    suspend fun searchFiltered(
        rawQuery: String,
        filters: SearchFilters = SearchFilters(),
        sort: SearchSort = SearchSort.NEWEST,
        cursor: SearchCursor? = null,
        pageSize: Int = DEFAULT_SEARCH_PAGE_SIZE,
        includeTotalCount: Boolean = (cursor == null),
    ): SearchPage = withContext(ioDispatcher) {
        val trimmed = rawQuery.trim()
        val ftsQuery = if (trimmed.isEmpty()) null else buildFtsPrefixQuery(trimmed)
        // Punctuation-only query cannot match any indexed token; return empty rather than all rows.
        if (trimmed.isNotEmpty() && ftsQuery == null) {
            return@withContext SearchPage(
                items = emptyList(),
                attachmentCounts = emptyMap(),
                totalCount = if (includeTotalCount) 0 else null,
                nextCursor = null,
            )
        }

        val safePageSize = pageSize.coerceIn(1, 200)
        val queries = SearchQueryBuilder.build(
            ftsQuery = ftsQuery,
            filters = filters,
            sort = sort,
            cursor = cursor,
            limitPlusOne = safePageSize + 1,
        )
        val rawRows = entryDao.rawSearchEntries(queries.pageQuery)
        val hasMore = rawRows.size > safePageSize
        val pageRows = if (hasMore) rawRows.take(safePageSize) else rawRows
        val total = if (includeTotalCount) entryDao.rawCountEntries(queries.countQuery) else null

        if (pageRows.isEmpty()) {
            return@withContext SearchPage(
                items = emptyList(),
                attachmentCounts = emptyMap(),
                totalCount = total,
                nextCursor = null,
            )
        }

        val ids = pageRows.map { it.id }
        val withTagsById = entryDao.getEntriesWithTagsByIds(ids).associateBy { it.entry.id }
        val orderedItems = ids.mapNotNull { id -> withTagsById[id]?.toDomain() }
        val counts = attachmentDao.getCountsForEntries(ids).associateBy { it.entryId }
        val nextCursor = if (hasMore) {
            val last = pageRows.last()
            SearchCursor(entryDate = last.entryDate, createdAt = last.createdAt, id = last.id)
        } else {
            null
        }
        SearchPage(
            items = orderedItems,
            attachmentCounts = counts,
            totalCount = total,
            nextCursor = nextCursor,
        )
    }

    /**
     * Renames a tag in a single transaction, preserving its UUID, bumping updatedAt on affected
     * entries, and keeping the FTS index synchronized. Returns [TagRenameResult.Conflict] if
     * another tag already uses the normalized new name.
     */
    suspend fun renameTag(tagId: Long, rawNewName: String): TagRenameResult = withContext(ioDispatcher) {
        val cleanName = normalizeSingleTag(rawNewName) ?: return@withContext TagRenameResult.InvalidName
        database.withTransaction {
            val existing = entryDao.getTagById(tagId) ?: return@withTransaction TagRenameResult.NotFound
            if (existing.name == cleanName) return@withTransaction TagRenameResult.Renamed

            val normalized = cleanName.lowercase(Locale.ROOT)
            val collision = entryDao.findTagByNormalizedName(normalized)
            if (collision != null && collision.id != tagId) {
                val withCount = entryDao.getTagWithCountById(collision.id) ?: TagWithCount(
                    id = collision.id,
                    uuid = collision.uuid,
                    name = collision.name,
                    normalizedName = collision.normalizedName,
                    entryCount = 0,
                )
                return@withTransaction TagRenameResult.Conflict(withCount)
            }

            entryDao.updateTagName(tagId, cleanName, normalized)
            val affectedIds = entryDao.getEntryIdsForTag(tagId)
            touchAndResyncEntriesInternal(affectedIds)
            TagRenameResult.Renamed
        }
    }

    /**
     * Merges [sourceTagId] into [targetTagId] in a single transaction, deduplicating entry links,
     * removing the source tag, bumping updatedAt on affected entries, and updating FTS.
     * Returns the number of entries that were tagged with the source tag.
     */
    suspend fun mergeTags(sourceTagId: Long, targetTagId: Long): Int = withContext(ioDispatcher) {
        if (sourceTagId == targetTagId) return@withContext 0
        database.withTransaction {
            if (entryDao.getTagById(sourceTagId) == null) return@withTransaction 0
            if (entryDao.getTagById(targetTagId) == null) return@withTransaction 0

            val affectedIds = entryDao.getEntryIdsForTag(sourceTagId)
            affectedIds.chunked(SQL_BATCH_SIZE).forEach { batch ->
                entryDao.insertCrossRefs(batch.map { entryId -> EntryTagCrossRef(entryId, targetTagId) })
            }
            entryDao.deleteCrossRefsForTag(sourceTagId)
            entryDao.deleteTagById(sourceTagId)
            touchAndResyncEntriesInternal(affectedIds)
            affectedIds.size
        }
    }

    /**
     * Deletes a tag in a single transaction without deleting any entries. Bumps updatedAt on
     * affected entries and updates FTS. Returns the number of entries the tag was removed from.
     */
    suspend fun deleteTag(tagId: Long): Int = withContext(ioDispatcher) {
        database.withTransaction {
            if (entryDao.getTagById(tagId) == null) return@withTransaction 0
            val affectedIds = entryDao.getEntryIdsForTag(tagId)
            entryDao.deleteTagById(tagId)
            touchAndResyncEntriesInternal(affectedIds)
            affectedIds.size
        }
    }

    private suspend fun touchAndResyncEntriesInternal(entryIds: List<Long>) {
        if (entryIds.isEmpty()) return
        val now = clockMillis()
        entryIds.chunked(SQL_BATCH_SIZE).forEach { batch ->
            entryDao.updateEntriesUpdatedAt(batch, now)
            val rows = entryDao.getEntriesWithTagsByIds(batch)
            for (row in rows) {
                syncFtsInternal(
                    entryId = row.entry.id,
                    title = row.entry.title,
                    body = row.entry.body,
                    tagNames = row.tags.map { it.name },
                )
            }
        }
    }

    suspend fun rebuildFtsIndex() = database.withTransaction {
        entryDao.clearAllFts()
        val all = entryDao.getAllWithTagsOnce()
        for (item in all) {
            syncFtsInternal(
                entryId = item.entry.id,
                title = item.entry.title,
                body = item.entry.body,
                tagNames = item.tags.map { it.name },
            )
        }
    }

    private suspend fun replaceTagsInternal(entryId: Long, tags: List<String>): List<String> {
        entryDao.clearTagsForEntry(entryId)
        if (tags.isEmpty()) return emptyList()

        val crossRefs = ArrayList<EntryTagCrossRef>(tags.size)
        val resolvedNames = ArrayList<String>(tags.size)
        for (displayName in tags) {
            val normalized = displayName.lowercase(Locale.ROOT)
            val existing = entryDao.findTagByNormalizedName(normalized)
            val (tagId, canonicalName) = if (existing != null) {
                existing.id to existing.name
            } else {
                val insertedId = entryDao.insertTag(
                    TagEntity(name = displayName, normalizedName = normalized),
                )
                if (insertedId != -1L) {
                    insertedId to displayName
                } else {
                    val reloaded = entryDao.findTagByNormalizedName(normalized)!!
                    reloaded.id to reloaded.name
                }
            }
            crossRefs.add(EntryTagCrossRef(entryId = entryId, tagId = tagId))
            resolvedNames.add(canonicalName)
        }
        entryDao.insertCrossRefs(crossRefs)
        return resolvedNames
    }

    private suspend fun syncFtsInternal(
        entryId: Long,
        title: String,
        body: String,
        tagNames: List<String>,
    ) {
        entryDao.deleteFtsByEntryId(entryId)
        entryDao.upsertFts(
            EntryFtsEntity(
                rowId = entryId,
                title = title,
                body = body,
                tags = tagNames.joinToString(separator = " "),
            ),
        )
    }

    companion object {
        private const val TAG_SEPARATOR = "\u001F"
        private const val MAX_TAG_LENGTH = 36
        private const val SQL_BATCH_SIZE = 500
        const val DEFAULT_SEARCH_PAGE_SIZE = 40

        fun normalizeSingleTag(raw: String): String? {
            val collapsed = raw.trim().replace(Regex("\\s+"), " ")
            if (collapsed.isEmpty()) return null
            return collapsed.take(MAX_TAG_LENGTH)
        }

        fun normalizeTagList(tags: List<String>): List<String> {
            val seen = LinkedHashSet<String>()
            val result = mutableListOf<String>()
            for (raw in tags) {
                val clean = normalizeSingleTag(raw) ?: continue
                val key = clean.lowercase(Locale.ROOT)
                if (seen.add(key)) {
                    result.add(clean)
                }
            }
            return result
        }

        fun serializeTags(tags: List<String>): String = tags.joinToString(TAG_SEPARATOR)

        fun deserializeTags(serialized: String): List<String> {
            if (serialized.isEmpty()) return emptyList()
            return serialized.split(TAG_SEPARATOR).filter { it.isNotBlank() }
        }

        /** Extracts safe word tokens matching our FTS4 tokenizer for both queries and highlighting. */
        fun extractSearchTokens(rawQuery: String): List<String> =
            rawQuery
                .trim()
                .split(Regex("\\s+"))
                .map { token -> token.filter { it.isLetterOrDigit() || it == '_' } }
                .filter { it.isNotEmpty() }

        /** Sanitizes free-text input into a safe FTS4 MATCH expression matching word prefixes. */
        fun buildFtsPrefixQuery(rawQuery: String): String? {
            val tokens = extractSearchTokens(rawQuery)
            if (tokens.isEmpty()) return null
            return tokens.joinToString(separator = " ") { "$it*" }
        }
    }
}

private fun EntryWithTags.toDomain(): JournalEntry = JournalEntry(
    id = entry.id,
    uuid = entry.uuid,
    title = entry.title,
    body = entry.body,
    mood = Mood.fromValue(entry.mood),
    entryDate = CalendarDate.parseOrToday(entry.entryDate),
    tags = tags.sortedBy { it.normalizedName }.map { it.name },
    createdAt = entry.createdAt,
    updatedAt = entry.updatedAt,
)

private fun DraftEntity.toDomain(): Draft = Draft(
    key = key,
    entryId = entryId,
    title = title,
    body = body,
    mood = Mood.fromValue(mood),
    entryDate = CalendarDate.parseOrToday(entryDate),
    tags = JournalRepository.deserializeTags(tagsSerialized),
    updatedAt = updatedAt,
)
