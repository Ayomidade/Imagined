package com.ayomidade.journal.android.data.local

import androidx.room.withTransaction
import com.ayomidade.journal.android.model.JournalTemplate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

class TemplateRepository(
    private val database: JournalDatabase,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val templateDao: TemplateDao = database.templateDao()

    fun observeTemplates(): Flow<List<JournalTemplate>> =
        templateDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun getTemplatesOnce(): List<JournalTemplate> = withContext(ioDispatcher) {
        templateDao.getAllOnce().map { it.toDomain() }
    }

    suspend fun createTemplate(name: String, body: String): Long? = withContext(ioDispatcher) {
        val cleanName = name.trim().take(MAX_NAME_LENGTH)
        if (cleanName.isEmpty()) return@withContext null
        val cleanBody = body.trimEnd()
        database.withTransaction {
            val now = clockMillis()
            val nextOrder = (templateDao.maxSortOrder() ?: -1) + 1
            templateDao.insert(
                TemplateEntity(
                    uuid = UUID.randomUUID().toString(),
                    name = cleanName,
                    body = cleanBody,
                    createdAt = now,
                    updatedAt = now,
                    sortOrder = nextOrder,
                ),
            )
        }
    }

    suspend fun updateTemplate(id: Long, name: String, body: String): Boolean = withContext(ioDispatcher) {
        val cleanName = name.trim().take(MAX_NAME_LENGTH)
        if (cleanName.isEmpty()) return@withContext false
        val cleanBody = body.trimEnd()
        database.withTransaction {
            val existing = templateDao.getById(id) ?: return@withTransaction false
            templateDao.update(
                existing.copy(
                    name = cleanName,
                    body = cleanBody,
                    updatedAt = clockMillis(),
                ),
            )
            true
        }
    }

    suspend fun deleteTemplate(id: Long) = withContext(ioDispatcher) {
        database.withTransaction {
            templateDao.deleteById(id)
        }
    }

    /** Swaps the sortOrder of the template at [fromIndex] with [toIndex] transactionally. */
    suspend fun moveTemplate(fromIndex: Int, toIndex: Int): Boolean = withContext(ioDispatcher) {
        if (fromIndex == toIndex) return@withContext false
        database.withTransaction {
            val ordered = templateDao.getAllOnce().toMutableList()
            if (fromIndex !in ordered.indices || toIndex !in ordered.indices) {
                return@withTransaction false
            }
            val moved = ordered.removeAt(fromIndex)
            ordered.add(toIndex, moved)
            val now = clockMillis()
            ordered.forEachIndexed { index, entity ->
                if (entity.sortOrder != index) {
                    templateDao.updateSortOrder(entity.id, index, now)
                }
            }
            true
        }
    }

    companion object {
        const val MAX_NAME_LENGTH = 60
    }
}

internal fun TemplateEntity.toDomain(): JournalTemplate = JournalTemplate(
    id = id,
    uuid = uuid,
    name = name,
    body = body,
    createdAt = createdAt,
    updatedAt = updatedAt,
    sortOrder = sortOrder,
)
