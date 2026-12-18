package com.ayomidade.journal.android.data.local

import com.ayomidade.journal.android.backup.BackupDestination
import com.ayomidade.journal.android.backup.BackupDestinationStatus
import com.ayomidade.journal.android.backup.BackupDestinationType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class BackupDestinationRepository(
    private val dao: BackupDestinationDao,
    private val settingsRepository: SettingsRepository,
) {
    fun observeAll(): Flow<List<BackupDestination>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    suspend fun getAllOnce(): List<BackupDestination> =
        dao.getAllOnce().map { it.toDomain() }

    suspend fun getEnabledOnce(): List<BackupDestination> =
        dao.getEnabledOnce().map { it.toDomain() }

    suspend fun getById(id: Long): BackupDestination? =
        dao.getById(id)?.toDomain()

    suspend fun getByUri(uri: String): BackupDestination? =
        dao.getByUri(uri)?.toDomain()

    suspend fun isUriUsedByOther(uri: String, excludeId: Long): Boolean =
        dao.countByUriExcluding(uri, excludeId) > 0

    suspend fun insert(
        type: BackupDestinationType,
        label: String,
        uri: String,
        keepCount: Int = BackupDestination.DEFAULT_KEEP_COUNT,
        enabled: Boolean = true,
    ): BackupDestination {
        val clampedKeep = if (type == BackupDestinationType.LOCAL_FOLDER) {
            BackupDestination.clampKeepCount(keepCount)
        } else {
            1
        }
        val entity = BackupDestinationEntity(
            type = type.storageValue,
            label = label.trim().ifBlank { type.storageValue },
            uri = uri,
            lastAttemptAt = null,
            lastSuccessAt = null,
            lastStatus = BackupDestinationStatus.NEVER_RUN.storageValue,
            lastSizeBytes = null,
            keepCount = clampedKeep,
            enabled = enabled,
        )
        val id = dao.insert(entity)
        syncCachedSummary()
        return entity.copy(id = id).toDomain()
    }

    suspend fun updateRunResult(
        id: Long,
        attemptAt: Long,
        successAt: Long?,
        status: BackupDestinationStatus,
        sizeBytes: Long?,
    ) {
        dao.updateRunResult(
            id = id,
            attemptAt = attemptAt,
            successAt = successAt,
            status = status.storageValue,
            sizeBytes = sizeBytes,
        )
        syncCachedSummary()
    }

    suspend fun setEnabled(id: Long, enabled: Boolean) {
        dao.updateEnabled(id, enabled)
        syncCachedSummary()
    }

    suspend fun setKeepCount(id: Long, keepCount: Int) {
        dao.updateKeepCount(id, BackupDestination.clampKeepCount(keepCount))
    }

    suspend fun updateUriAndLabel(
        id: Long,
        uri: String,
        label: String,
        status: BackupDestinationStatus,
    ) {
        dao.updateUriAndLabel(
            id = id,
            uri = uri,
            label = label.trim(),
            status = status.storageValue,
        )
        syncCachedSummary()
    }

    suspend fun deleteById(id: Long) {
        dao.deleteById(id)
        syncCachedSummary()
    }

    suspend fun syncCachedSummary() {
        val enabled = dao.getEnabledOnce().map { it.toDomain() }
        val lastFolder = enabled
            .filter { it.type == BackupDestinationType.LOCAL_FOLDER && it.lastStatus.isSuccess }
            .mapNotNull { it.lastSuccessAt }
            .maxOrNull()
        val lastCloud = enabled
            .filter { it.type == BackupDestinationType.CLOUD_FILE && it.lastStatus.isSuccess }
            .mapNotNull { it.lastSuccessAt }
            .maxOrNull()
        val needsAttention = enabled.any { it.lastStatus == BackupDestinationStatus.NEEDS_ATTENTION }
        settingsRepository.updateCachedDestinationSummary(
            lastFolderBackupAt = lastFolder,
            lastCloudBackupAt = lastCloud,
            needsAttention = needsAttention,
        )
    }

    private fun BackupDestinationEntity.toDomain(): BackupDestination = BackupDestination(
        id = id,
        type = BackupDestinationType.fromStorage(type),
        label = label,
        uri = uri,
        lastAttemptAt = lastAttemptAt,
        lastSuccessAt = lastSuccessAt,
        lastStatus = BackupDestinationStatus.fromStorage(lastStatus),
        lastSizeBytes = lastSizeBytes,
        keepCount = BackupDestination.clampKeepCount(keepCount),
        enabled = enabled,
    )
}
