package com.ayomidade.journal.android.backup

import com.ayomidade.journal.android.data.local.AttachmentDao
import com.ayomidade.journal.android.data.local.AttachmentEntity
import com.ayomidade.journal.android.data.local.DraftDao
import com.ayomidade.journal.android.data.local.EntryDao
import com.ayomidade.journal.android.data.local.EntryEntity
import com.ayomidade.journal.android.data.local.EntryFtsEntity
import com.ayomidade.journal.android.data.local.EntryTagCrossRef
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.TagEntity
import com.ayomidade.journal.android.data.local.TemplateDao
import com.ayomidade.journal.android.data.local.TemplateEntity
import com.ayomidade.journal.android.model.AttachmentState
import java.util.Locale

/**
 * Applies Replace and Merge restore operations and FTS rebuilds inside an enclosing
 * Room database transaction.
 */
internal class BackupDatabaseApplier(
    private val entryDao: EntryDao,
    private val draftDao: DraftDao,
    private val attachmentDao: AttachmentDao,
    private val templateDao: TemplateDao,
) {
    suspend fun replaceAll(
        data: BackupData,
        attachments: List<BackupAttachment>,
    ): RestoreResult {
        draftDao.deleteAll()
        entryDao.clearAllFts()
        attachmentDao.deleteAll()
        entryDao.deleteAllCrossRefs()
        entryDao.deleteAllEntries()
        entryDao.deleteAllTags()
        templateDao.deleteAll()

        val tagIdByUuid = HashMap<String, Long>(data.tags.size * 2)
        if (data.tags.isNotEmpty()) {
            val tagEntities = data.tags.map { tag ->
                val cleanName = JournalRepository.normalizeSingleTag(tag.name)!!
                TagEntity(
                    uuid = tag.uuid,
                    name = cleanName,
                    normalizedName = cleanName.lowercase(Locale.ROOT),
                )
            }
            tagEntities.chunked(BATCH_SIZE).forEachIndexed { batchIndex, batch ->
                val ids = entryDao.insertTags(batch)
                val base = batchIndex * BATCH_SIZE
                ids.forEachIndexed { i, id ->
                    tagIdByUuid[data.tags[base + i].uuid] = id
                }
            }
        }

        val entryIdByUuid = HashMap<String, Long>(data.entries.size * 2)
        if (data.entries.isNotEmpty()) {
            val entryEntities = data.entries.map { entry ->
                EntryEntity(
                    uuid = entry.uuid,
                    title = entry.title,
                    body = entry.body,
                    mood = entry.mood,
                    entryDate = entry.entryDate,
                    createdAt = entry.createdAt,
                    updatedAt = entry.updatedAt,
                    pinnedAt = if (entry.hidden) null else entry.pinnedAt,
                    hidden = entry.hidden,
                )
            }
            entryEntities.chunked(BATCH_SIZE).forEachIndexed { batchIndex, batch ->
                val ids = entryDao.insertEntries(batch)
                val base = batchIndex * BATCH_SIZE
                ids.forEachIndexed { i, id ->
                    entryIdByUuid[data.entries[base + i].uuid] = id
                }
            }
        }

        if (data.entryTags.isNotEmpty()) {
            val refs = data.entryTags.map { link ->
                EntryTagCrossRef(
                    entryId = entryIdByUuid.getValue(link.entryUuid),
                    tagId = tagIdByUuid.getValue(link.tagUuid),
                )
            }
            refs.chunked(BATCH_SIZE).forEach { batch ->
                entryDao.insertCrossRefs(batch)
            }
        }

        if (attachments.isNotEmpty()) {
            val entities = attachments.map { att -> att.toEntity(entryIdByUuid.getValue(att.entryUuid)) }
            entities.chunked(BATCH_SIZE).forEach { batch ->
                attachmentDao.insertAll(batch)
            }
        }

        if (data.templates.isNotEmpty()) {
            val templateEntities = data.templates.map { it.toEntity() }
            templateEntities.chunked(BATCH_SIZE).forEach { batch ->
                templateDao.insertAll(batch)
            }
        }

        return RestoreResult(
            mode = RestoreMode.REPLACE,
            addedCount = data.entries.size,
            updatedCount = 0,
            unchangedCount = 0,
            totalEntries = data.entries.size,
            totalTags = data.tags.size,
            restoredAttachments = attachments.size,
        )
    }

    suspend fun merge(
        data: BackupData,
        attachments: List<BackupAttachment>,
    ): RestoreResult {
        val existingTags = entryDao.getAllTagsOnce()
        val tagIdByUuid = HashMap<String, Long>((existingTags.size + data.tags.size) * 2)
        val tagIdByNormalized = HashMap<String, Long>((existingTags.size + data.tags.size) * 2)
        val existingTagById = HashMap<Long, TagEntity>(existingTags.size * 2)
        for (tag in existingTags) {
            tagIdByUuid[tag.uuid] = tag.id
            tagIdByNormalized[tag.normalizedName] = tag.id
            existingTagById[tag.id] = tag
        }

        val backupEntryUpdatedAtByUuid = HashMap<String, Long>(data.entries.size * 2)
        for (entry in data.entries) {
            backupEntryUpdatedAtByUuid[entry.uuid] = entry.updatedAt
        }
        val backupMaxUpdatedAtByTagUuid = HashMap<String, Long>(data.tags.size * 2)
        for (link in data.entryTags) {
            val entryUpdated = backupEntryUpdatedAtByUuid[link.entryUuid] ?: continue
            val prev = backupMaxUpdatedAtByTagUuid[link.tagUuid]
            if (prev == null || entryUpdated > prev) {
                backupMaxUpdatedAtByTagUuid[link.tagUuid] = entryUpdated
            }
        }

        for (backupTag in data.tags) {
            val cleanName = JournalRepository.normalizeSingleTag(backupTag.name)!!
            val normalized = cleanName.lowercase(Locale.ROOT)
            val matchedByUuidId = tagIdByUuid[backupTag.uuid]
            val resolvedId = if (matchedByUuidId != null) {
                val localTag = existingTagById[matchedByUuidId]
                val collidingId = tagIdByNormalized[normalized]
                if (localTag != null && localTag.name != cleanName &&
                    (collidingId == null || collidingId == matchedByUuidId)
                ) {
                    val backupMax = backupMaxUpdatedAtByTagUuid[backupTag.uuid] ?: Long.MIN_VALUE
                    val localMax = entryDao.getMaxEntryUpdatedAtForTag(matchedByUuidId) ?: Long.MIN_VALUE
                    if (backupMax > localMax) {
                        entryDao.updateTagName(matchedByUuidId, cleanName, normalized)
                        if (tagIdByNormalized[localTag.normalizedName] == matchedByUuidId) {
                            tagIdByNormalized.remove(localTag.normalizedName)
                        }
                        tagIdByNormalized[normalized] = matchedByUuidId
                        existingTagById[matchedByUuidId] = localTag.copy(
                            name = cleanName,
                            normalizedName = normalized,
                        )
                    }
                }
                matchedByUuidId
            } else {
                tagIdByNormalized[normalized] ?: run {
                    val insertedId = entryDao.insertTag(
                        TagEntity(
                            uuid = backupTag.uuid,
                            name = cleanName,
                            normalizedName = normalized,
                        ),
                    )
                    if (insertedId != -1L) {
                        insertedId
                    } else {
                        (entryDao.findTagByUuid(backupTag.uuid)
                            ?: entryDao.findTagByNormalizedName(normalized))!!.id
                    }
                }
            }
            tagIdByUuid[backupTag.uuid] = resolvedId
            if (matchedByUuidId == null || existingTagById[matchedByUuidId]?.normalizedName == normalized) {
                tagIdByNormalized[normalized] = resolvedId
            }
        }

        val tagUuidsByEntryUuid = HashMap<String, MutableList<String>>(data.entryTags.size)
        for (link in data.entryTags) {
            tagUuidsByEntryUuid.getOrPut(link.entryUuid) { mutableListOf() }.add(link.tagUuid)
        }

        val existingEntries = entryDao.getAllEntriesOnce().associateBy { it.uuid }
        val entryIdByUuid = HashMap<String, Long>((existingEntries.size + data.entries.size) * 2)
        for ((uuid, entity) in existingEntries) {
            entryIdByUuid[uuid] = entity.id
        }

        var added = 0
        var updated = 0
        var unchanged = 0
        val newCrossRefs = mutableListOf<EntryTagCrossRef>()

        for (backupEntry in data.entries) {
            val existing = existingEntries[backupEntry.uuid]
            val linkedTagUuids = tagUuidsByEntryUuid[backupEntry.uuid].orEmpty()
            if (existing == null) {
                val newId = entryDao.insertEntry(
                    EntryEntity(
                        uuid = backupEntry.uuid,
                        title = backupEntry.title,
                        body = backupEntry.body,
                        mood = backupEntry.mood,
                        entryDate = backupEntry.entryDate,
                        createdAt = backupEntry.createdAt,
                        updatedAt = backupEntry.updatedAt,
                        pinnedAt = if (backupEntry.hidden) null else backupEntry.pinnedAt,
                        hidden = backupEntry.hidden,
                    ),
                )
                entryIdByUuid[backupEntry.uuid] = newId
                for (tagUuid in linkedTagUuids) {
                    newCrossRefs.add(EntryTagCrossRef(newId, tagIdByUuid.getValue(tagUuid)))
                }
                added++
            } else if (backupEntry.updatedAt > existing.updatedAt) {
                // Uses @Update so attachment rows linked to this entry are never cascaded.
                entryDao.updateEntry(
                    existing.copy(
                        title = backupEntry.title,
                        body = backupEntry.body,
                        mood = backupEntry.mood,
                        entryDate = backupEntry.entryDate,
                        createdAt = backupEntry.createdAt,
                        updatedAt = backupEntry.updatedAt,
                        pinnedAt = if (backupEntry.hidden) null else backupEntry.pinnedAt,
                        hidden = backupEntry.hidden,
                    ),
                )
                entryDao.clearTagsForEntry(existing.id)
                for (tagUuid in linkedTagUuids) {
                    newCrossRefs.add(EntryTagCrossRef(existing.id, tagIdByUuid.getValue(tagUuid)))
                }
                updated++
            } else {
                unchanged++
            }
            if (newCrossRefs.size >= BATCH_SIZE) {
                entryDao.insertCrossRefs(newCrossRefs)
                newCrossRefs.clear()
            }
        }
        if (newCrossRefs.isNotEmpty()) {
            entryDao.insertCrossRefs(newCrossRefs)
        }

        var addedAttachments = 0
        if (attachments.isNotEmpty()) {
            val existingAttachmentUuids = attachmentDao.getAllOnce().mapTo(HashSet()) { it.uuid }
            val toInsert = mutableListOf<AttachmentEntity>()
            for (att in attachments) {
                if (att.uuid in existingAttachmentUuids) continue
                val entryId = entryIdByUuid[att.entryUuid] ?: continue
                toInsert.add(att.toEntity(entryId))
                existingAttachmentUuids.add(att.uuid)
                addedAttachments++
            }
            toInsert.chunked(BATCH_SIZE).forEach { batch ->
                attachmentDao.insertAll(batch)
            }
        }

        if (data.templates.isNotEmpty()) {
            val existingByUuid = templateDao.getAllOnce().associateBy { it.uuid }
            val toInsert = mutableListOf<TemplateEntity>()
            for (backupTemplate in data.templates) {
                val existing = existingByUuid[backupTemplate.uuid]
                if (existing == null) {
                    toInsert.add(backupTemplate.toEntity())
                } else if (backupTemplate.updatedAt > existing.updatedAt) {
                    templateDao.update(
                        existing.copy(
                            name = backupTemplate.name.trim(),
                            body = backupTemplate.body,
                            createdAt = backupTemplate.createdAt,
                            updatedAt = backupTemplate.updatedAt,
                            sortOrder = backupTemplate.sortOrder,
                        ),
                    )
                }
            }
            toInsert.chunked(BATCH_SIZE).forEach { batch ->
                templateDao.insertAll(batch)
            }
        }

        return RestoreResult(
            mode = RestoreMode.MERGE,
            addedCount = added,
            updatedCount = updated,
            unchangedCount = unchanged,
            totalEntries = entryDao.countAllEntries(),
            totalTags = entryDao.getAllTagsOnce().size,
            restoredAttachments = addedAttachments,
        )
    }

    suspend fun rebuildAndVerifyFts() {
        entryDao.clearAllFts()
        val entries = entryDao.getAllEntriesOnce()
        val tagNameById = entryDao.getAllTagsOnce().associate { it.id to it.name }
        val tagNamesByEntryId = HashMap<Long, MutableList<String>>(entries.size)
        for (ref in entryDao.getAllCrossRefsOnce()) {
            val name = tagNameById[ref.tagId] ?: continue
            tagNamesByEntryId.getOrPut(ref.entryId) { mutableListOf() }.add(name)
        }
        val ftsRows = entries.map { entry ->
            EntryFtsEntity(
                rowId = entry.id,
                title = entry.title,
                body = entry.body,
                tags = tagNamesByEntryId[entry.id].orEmpty().joinToString(separator = " "),
            )
        }
        ftsRows.chunked(BATCH_SIZE).forEach { batch ->
            entryDao.upsertFtsAll(batch)
        }
        val ftsCount = entryDao.countFtsRows()
        if (ftsCount != entries.size) {
            throw IllegalStateException("FTS verification failed: expected ${entries.size}, found $ftsCount")
        }
    }

    private fun BackupAttachment.toEntity(entryId: Long): AttachmentEntity = AttachmentEntity(
        uuid = uuid,
        entryId = entryId,
        draftKey = null,
        type = type,
        mimeType = mimeType,
        byteSize = byteSize,
        durationMs = durationMs,
        width = width,
        height = height,
        sha256 = sha256.lowercase(Locale.ROOT),
        createdAt = createdAt,
        state = AttachmentState.ACTIVE.storageValue,
        pendingDeleteAt = null,
        isFileMissing = false,
    )

    private fun BackupTemplate.toEntity(): TemplateEntity = TemplateEntity(
        uuid = uuid,
        name = name.trim(),
        body = body,
        createdAt = createdAt,
        updatedAt = updatedAt,
        sortOrder = sortOrder,
    )

    companion object {
        private const val BATCH_SIZE = 500
    }
}
