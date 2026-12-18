package com.ayomidade.journal.android.data.local

import androidx.room.withTransaction
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.CalendarDaySummary
import com.ayomidade.journal.android.model.DeletedEntrySnapshot
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.EntryVisibilityFilter
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.JournalYearMonth
import com.ayomidade.journal.android.insights.OnThisDayMatcher
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.PinToggleResult
import com.ayomidade.journal.android.model.SearchCursor
import com.ayomidade.journal.android.model.SearchFilters
import com.ayomidade.journal.android.model.SearchPage
import com.ayomidade.journal.android.model.SearchSort
import com.ayomidade.journal.android.model.TagRenameResult
import com.ayomidade.journal.android.model.TagWithCount
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Locale

class JournalRepository(
    private val database: JournalDatabase,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val onAttachmentsPurged: suspend (List<String>) -> Unit = {},
    private val onEntriesChanged: suspend () -> Unit = {},
    private val onEntryCreated: suspend () -> Unit = {},
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val entryDao: EntryDao = database.entryDao()
    private val draftDao: DraftDao = database.draftDao()
    private val attachmentDao: AttachmentDao = database.attachmentDao()

    fun observeEntries(): Flow<List<JournalEntry>> =
        entryDao.observeAllWithTags().map { list -> list.map { it.toDomain() } }

    fun observePinnedEntries(): Flow<List<JournalEntry>> =
        entryDao.observePinnedWithTags().map { list -> list.map { it.toDomain() } }

    fun observeHiddenEntries(): Flow<List<JournalEntry>> =
        entryDao.observeHiddenWithTags().map { list -> list.map { it.toDomain() } }

    fun observeHiddenEntryCount(): Flow<Int> = entryDao.observeHiddenEntryCount()

    suspend fun countHiddenEntries(): Int = withContext(ioDispatcher) { entryDao.countHiddenEntries() }

    fun observeEntryCount(): Flow<Int> = entryDao.observeEntryCount()

    suspend fun countEntries(): Int = withContext(ioDispatcher) { entryDao.countEntries() }

    suspend fun countEntriesForDate(date: CalendarDate): Int =
        withContext(ioDispatcher) { entryDao.countEntriesForDate(date.toIsoString()) }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeOnThisDay(today: CalendarDate): Flow<List<JournalEntry>> =
        entryDao.observeEarliestEntryDate()
            .distinctUntilChanged()
            .flatMapLatest { earliestIso ->
                val earliest = CalendarDate.parseOrNull(earliestIso) ?: return@flatMapLatest flowOf(emptyList())
                val dates = OnThisDayMatcher.candidateDatesFor(today, earliest.year)
                if (dates.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    entryDao.observeEntriesForDates(dates).map { list -> list.map { it.toDomain() } }
                }
            }

    suspend fun getOnThisDay(today: CalendarDate): List<JournalEntry> = withContext(ioDispatcher) {
        val earliestIso = entryDao.getEarliestEntryDateOnce() ?: return@withContext emptyList()
        val earliest = CalendarDate.parseOrNull(earliestIso) ?: return@withContext emptyList()
        val dates = OnThisDayMatcher.candidateDatesFor(today, earliest.year)
        if (dates.isEmpty()) return@withContext emptyList()
        entryDao.getEntriesForDatesOnce(dates).map { it.toDomain() }
    }

    fun observeEntry(entryId: Long): Flow<JournalEntry?> =
        entryDao.observeByIdWithTags(entryId).map { it?.toDomain() }

    suspend fun getEntry(entryId: Long): JournalEntry? =
        entryDao.getByIdWithTags(entryId)?.toDomain()

    fun observeAllTagNames(): Flow<List<String>> =
        entryDao.observeAllTags().map { list -> list.map { it.name } }

    fun observeTagsWithCounts(): Flow<List<TagWithCount>> =
        entryDao.observeTagsWithCounts()

    fun observeAllTagsWithCounts(): Flow<List<TagWithCount>> =
        entryDao.observeAllTagsWithCounts()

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

    suspend fun getDraft(entryId: Long?, isVaultNew: Boolean = false): Draft? =
        draftDao.getByKey(Draft.keyFor(entryId, isVaultNew))?.toDomain()

    suspend fun saveDraft(
        entryId: Long?,
        title: String,
        body: String,
        mood: Mood,
        entryDate: CalendarDate,
        tags: List<String>,
        isVaultNew: Boolean = false,
    ) {
        val cleanedTags = normalizeTagList(tags)
        val draft = DraftEntity(
            key = Draft.keyFor(entryId, isVaultNew),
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

    suspend fun deleteDraft(entryId: Long?, isVaultNew: Boolean = false) {
        val key = Draft.keyFor(entryId, isVaultNew)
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
        hidden: Boolean = false,
    ): Long = database.withTransaction {
        val now = clockMillis()
        val trimmedTitle = title.trim()
        val trimmedBody = body.trimEnd()
        val cleanedTags = normalizeTagList(tags)
        val draftKey = Draft.keyFor(null, isVault = hidden)

        val entity = EntryEntity(
            title = trimmedTitle,
            body = trimmedBody,
            mood = mood.value,
            entryDate = entryDate.toIsoString(),
            createdAt = now,
            updatedAt = now,
            hidden = hidden,
        )
        val id = entryDao.insertEntry(entity)
        val storedTagNames = replaceTagsInternal(id, cleanedTags)
        syncFtsInternal(id, trimmedTitle, trimmedBody, storedTagNames)
        attachmentDao.transferDraftToEntry(draftKey, id)
        draftDao.deleteByKey(draftKey)
        id
    }.also {
        onEntriesChanged()
        onEntryCreated()
    }

    suspend fun updateEntry(
        entryId: Long,
        title: String,
        body: String,
        mood: Mood,
        entryDate: CalendarDate,
        tags: List<String>,
    ) {
        val didUpdate = database.withTransaction {
            val existing = entryDao.getByIdWithTags(entryId) ?: return@withTransaction false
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
            true
        }
        if (didUpdate) {
            onEntriesChanged()
        }
    }

    suspend fun togglePin(entryId: Long): PinToggleResult = database.withTransaction {
        val existing = entryDao.getByIdWithTags(entryId)?.entry ?: return@withTransaction PinToggleResult.NotFound
        if (existing.hidden) return@withTransaction PinToggleResult.NotFound
        val now = clockMillis()
        val previous = existing.pinnedAt
        if (previous != null) {
            entryDao.updatePinnedAt(entryId, null, now)
            PinToggleResult.Unpinned(previousPinnedAt = previous)
        } else {
            if (entryDao.countPinned() >= MAX_PINNED_ENTRIES) {
                return@withTransaction PinToggleResult.LimitReached
            }
            entryDao.updatePinnedAt(entryId, now, now)
            PinToggleResult.Pinned
        }
    }

    suspend fun setPinnedAt(entryId: Long, pinnedAt: Long?): Boolean = database.withTransaction {
        val existing = entryDao.getByIdWithTags(entryId)?.entry ?: return@withTransaction false
        if (existing.hidden) return@withTransaction false
        if (pinnedAt != null && existing.pinnedAt == null && entryDao.countPinned() >= MAX_PINNED_ENTRIES) {
            return@withTransaction false
        }
        entryDao.updatePinnedAt(entryId, pinnedAt, clockMillis())
        true
    }

    /** Moves an entry into or out of the private vault. Moving in clears any pin slot. */
    suspend fun setEntryHidden(entryId: Long, hidden: Boolean): Boolean = withContext(ioDispatcher) {
        val updated = database.withTransaction {
            val existing = entryDao.getByIdWithTags(entryId)?.entry ?: return@withTransaction false
            val nextPinnedAt = if (hidden) null else existing.pinnedAt
            entryDao.updateHidden(entryId, hidden, nextPinnedAt, clockMillis())
            true
        }
        if (updated) {
            onEntriesChanged()
        }
        updated
    }

    /** Permanently deletes all hidden entries, their drafts, FTS rows, and attachment files. */
    suspend fun deleteAllHiddenEntries(): Int = withContext(ioDispatcher) {
        val (deletedCount, uuidsToPurge) = database.withTransaction {
            val hiddenIds = entryDao.getHiddenEntryIdsOnce()
            val uuids = LinkedHashSet<String>()
            attachmentDao.getAllForDraftOnce(Draft.NEW_VAULT_ENTRY_KEY).forEach { uuids.add(it.uuid) }
            attachmentDao.deleteAllForDraft(Draft.NEW_VAULT_ENTRY_KEY)
            draftDao.deleteByKey(Draft.NEW_VAULT_ENTRY_KEY)
            if (hiddenIds.isNotEmpty()) {
                hiddenIds.chunked(SQL_BATCH_SIZE).forEach { batch ->
                    attachmentDao.getAllForEntries(batch).forEach { uuids.add(it.uuid) }
                    for (id in batch) {
                        attachmentDao.getAllForDraftOnce(id).forEach { uuids.add(it.uuid) }
                        attachmentDao.deleteAllForDraft(id)
                        draftDao.deleteByKey(id)
                    }
                    attachmentDao.deleteAllForEntries(batch)
                    draftDao.deleteByEntryIds(batch)
                    entryDao.deleteFtsByEntryIds(batch)
                    entryDao.deleteEntriesByIds(batch)
                }
            }
            hiddenIds.size to uuids.toList()
        }
        if (uuidsToPurge.isNotEmpty()) {
            onAttachmentsPurged(uuidsToPurge)
        }
        if (deletedCount > 0) {
            onEntriesChanged()
        }
        deletedCount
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
                pinnedAt = existing.entry.pinnedAt,
                hidden = existing.entry.hidden,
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
        if (snapshot != null) {
            onEntriesChanged()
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
            pinnedAt = if (snapshot.hidden) null else snapshot.pinnedAt,
            hidden = snapshot.hidden,
        )
        val id = entryDao.insertEntry(entity)
        val storedTagNames = replaceTagsInternal(id, normalizeTagList(snapshot.tags))
        syncFtsInternal(id, snapshot.title, snapshot.body, storedTagNames)
        if (snapshot.attachmentUuids.isNotEmpty()) {
            attachmentDao.restoreForEntryByUuids(id, snapshot.attachmentUuids)
        }
        id
    }.also { onEntriesChanged() }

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
        visibility: EntryVisibilityFilter = EntryVisibilityFilter.VISIBLE_ONLY,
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
            visibility = visibility,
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

            val visibleAffectedCount = entryDao.getTagWithCountById(sourceTagId)?.entryCount ?: 0
            val affectedIds = entryDao.getEntryIdsForTag(sourceTagId)
            affectedIds.chunked(SQL_BATCH_SIZE).forEach { batch ->
                entryDao.insertCrossRefs(batch.map { entryId -> EntryTagCrossRef(entryId, targetTagId) })
            }
            entryDao.deleteCrossRefsForTag(sourceTagId)
            entryDao.deleteTagById(sourceTagId)
            touchAndResyncEntriesInternal(affectedIds)
            visibleAffectedCount
        }
    }

    /**
     * Deletes a tag in a single transaction without deleting any entries. Bumps updatedAt on
     * affected entries and updates FTS. Returns the number of visible entries the tag was removed from.
     */
    suspend fun deleteTag(tagId: Long): Int = withContext(ioDispatcher) {
        database.withTransaction {
            if (entryDao.getTagById(tagId) == null) return@withTransaction 0
            val visibleAffectedCount = entryDao.getTagWithCountById(tagId)?.entryCount ?: 0
            val affectedIds = entryDao.getEntryIdsForTag(tagId)
            entryDao.deleteTagById(tagId)
            touchAndResyncEntriesInternal(affectedIds)
            visibleAffectedCount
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
        const val MAX_PINNED_ENTRIES = 5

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
    pinnedAt = entry.pinnedAt,
    hidden = entry.hidden,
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
