package com.ayomidade.journal.android.data.local

import androidx.room.withTransaction
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.DeletedEntrySnapshot
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.Mood
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

class JournalRepository(
    private val database: JournalDatabase,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    private val entryDao: EntryDao = database.entryDao()
    private val draftDao: DraftDao = database.draftDao()

    fun observeEntries(): Flow<List<JournalEntry>> =
        entryDao.observeAllWithTags().map { list -> list.map { it.toDomain() } }

    fun observeEntryCount(): Flow<Int> = entryDao.observeEntryCount()

    fun observeEntry(entryId: Long): Flow<JournalEntry?> =
        entryDao.observeByIdWithTags(entryId).map { it?.toDomain() }

    suspend fun getEntry(entryId: Long): JournalEntry? =
        entryDao.getByIdWithTags(entryId)?.toDomain()

    fun observeAllTagNames(): Flow<List<String>> =
        entryDao.observeAllTags().map { list -> list.map { it.name } }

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
        draftDao.deleteByKey(Draft.keyFor(entryId))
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
        draftDao.deleteByKey(entryId)
    }

    suspend fun deleteEntry(entryId: Long): DeletedEntrySnapshot? = database.withTransaction {
        val existing = entryDao.getByIdWithTags(entryId) ?: return@withTransaction null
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
        )
        entryDao.deleteFtsByEntryId(entryId)
        entryDao.deleteEntryById(entryId)
        draftDao.deleteByKey(entryId)
        snapshot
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
        id
    }

    /** Full-text search across title, body, and tag names. Exposed now for Phase 3 and tests. */
    suspend fun searchEntries(rawQuery: String): List<JournalEntry> {
        val sanitized = buildFtsPrefixQuery(rawQuery) ?: return emptyList()
        return entryDao.searchWithTags(sanitized).map { it.toDomain() }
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

        /** Sanitizes free-text input into a safe FTS4 MATCH expression matching word prefixes. */
        fun buildFtsPrefixQuery(rawQuery: String): String? {
            val tokens = rawQuery
                .trim()
                .split(Regex("\\s+"))
                .map { token -> token.filter { it.isLetterOrDigit() || it == '_' } }
                .filter { it.isNotEmpty() }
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
