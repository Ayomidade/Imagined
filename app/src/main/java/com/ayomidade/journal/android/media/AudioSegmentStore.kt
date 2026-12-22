package com.ayomidade.journal.android.media

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

enum class RecordingSessionStatus {
    RECORDING,
    PAUSED,
    NEEDS_JOIN,
    READY,
}

/**
 * Small non-sensitive state file persisted alongside audio recording segments so unfinished
 * recordings survive app crashes or phone restarts. Never stores journal text, titles, or tags.
 */
@Serializable
data class RecordingSessionState(
    val sessionId: String,
    val targetEntryId: Long? = null,
    val targetDraftKey: Long = 0L,
    val isVaultNew: Boolean = false,
    val startedAtUtcMs: Long = 0L,
    val accumulatedActiveMs: Long = 0L,
    val segmentFileNames: List<String> = emptyList(),
    val status: String = RecordingSessionStatus.RECORDING.name,
    val joinedFileName: String? = null,
    val lowSpaceStopped: Boolean = false,
    val reachedLimit: Boolean = false,
    val wasInterrupted: Boolean = false,
) {
    val parsedStatus: RecordingSessionStatus
        get() = runCatching { RecordingSessionStatus.valueOf(status) }
            .getOrDefault(RecordingSessionStatus.RECORDING)
}

/**
 * Manages crash-safe rolling audio segments and their state metadata inside the app's private
 * cache directory (`cacheDir/audio_temp/sessions/<sessionId>/`).
 */
class AudioSegmentStore(
    private val sessionsRootDir: File,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun sessionDir(sessionId: String): File {
        require(isSafeName(sessionId)) { "Invalid recording session id" }
        return File(sessionsRootDir, sessionId)
    }

    fun createSession(
        targetEntryId: Long?,
        targetDraftKey: Long,
        isVaultNew: Boolean,
        startedAtUtcMs: Long,
    ): RecordingSessionState {
        sessionsRootDir.mkdirs()
        val sessionId = UUID.randomUUID().toString()
        val dir = sessionDir(sessionId).apply { mkdirs() }
        val firstSegmentName = segmentFileName(0)
        File(dir, firstSegmentName).createNewFile()
        val state = RecordingSessionState(
            sessionId = sessionId,
            targetEntryId = targetEntryId,
            targetDraftKey = targetDraftKey,
            isVaultNew = isVaultNew,
            startedAtUtcMs = startedAtUtcMs,
            accumulatedActiveMs = 0L,
            segmentFileNames = listOf(firstSegmentName),
            status = RecordingSessionStatus.RECORDING.name,
        )
        writeState(state)
        return state
    }

    fun segmentFile(sessionId: String, fileName: String): File {
        require(isSafeName(fileName)) { "Invalid segment file name" }
        return File(sessionDir(sessionId), fileName)
    }

    fun createNextSegmentFile(state: RecordingSessionState): Pair<RecordingSessionState, File> {
        val nextIndex = state.segmentFileNames.size
        val nextName = segmentFileName(nextIndex)
        val dir = sessionDir(state.sessionId).apply { mkdirs() }
        val nextFile = File(dir, nextName)
        val updated = state.copy(segmentFileNames = state.segmentFileNames + nextName)
        writeState(updated)
        return updated to nextFile
    }

    fun joinedOutputFile(sessionId: String): File {
        val dir = sessionDir(sessionId).apply { mkdirs() }
        return File(dir, JOINED_FILE_NAME)
    }

    fun writeState(state: RecordingSessionState) {
        val dir = sessionDir(state.sessionId).apply { mkdirs() }
        val target = File(dir, STATE_FILE_NAME)
        val temp = File(dir, "$STATE_FILE_NAME.tmp")
        temp.writeText(json.encodeToString(state), Charsets.UTF_8)
        if (target.exists() && !temp.renameTo(target)) {
            target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        } else if (!target.exists() && !temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    fun readState(sessionId: String): RecordingSessionState? {
        val file = File(sessionDir(sessionId), STATE_FILE_NAME)
        if (!file.isFile) return null
        return runCatching {
            json.decodeFromString(RecordingSessionState.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    fun listValidSegments(state: RecordingSessionState): List<File> {
        val dir = sessionDir(state.sessionId)
        return state.segmentFileNames.mapNotNull { name ->
            if (!isSafeName(name)) return@mapNotNull null
            val f = File(dir, name)
            if (f.isFile && f.length() > 0L) f else null
        }
    }

    /**
     * Returns the most recent unfinished session that contains recoverable audio bytes,
     * excluding [activeSessionId] if a recording is currently live in memory.
     */
    fun findRecoverableSession(activeSessionId: String? = null): RecordingSessionState? {
        if (!sessionsRootDir.isDirectory) return null
        val dirs = sessionsRootDir.listFiles()?.filter { it.isDirectory } ?: return null
        val candidates = dirs.mapNotNull { dir ->
            val id = dir.name
            if (id == activeSessionId || !isSafeName(id)) return@mapNotNull null
            val state = readState(id) ?: return@mapNotNull null
            val hasJoined = state.joinedFileName?.let { name ->
                isSafeName(name) && File(dir, name).let { it.isFile && it.length() > 0L }
            } == true
            val hasSegments = listValidSegments(state).isNotEmpty()
            if (hasJoined || hasSegments) state else null
        }
        return candidates.maxByOrNull { it.startedAtUtcMs }
    }

    fun totalSessionBytes(sessionId: String): Long {
        val dir = runCatching { sessionDir(sessionId) }.getOrNull() ?: return 0L
        if (!dir.isDirectory) return 0L
        return dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
    }

    fun overwriteAndDeleteSession(sessionId: String) {
        val dir = runCatching { sessionDir(sessionId) }.getOrNull() ?: return
        if (!dir.exists()) return
        dir.listFiles()?.forEach { child ->
            if (child.isFile) {
                EncryptedMediaFile.overwriteAndDelete(child)
            } else {
                child.deleteRecursively()
            }
        }
        dir.delete()
    }

    fun overwriteAndDeleteSegmentsOnly(state: RecordingSessionState) {
        val dir = sessionDir(state.sessionId)
        for (name in state.segmentFileNames) {
            if (!isSafeName(name)) continue
            val file = File(dir, name)
            if (file.isFile) {
                EncryptedMediaFile.overwriteAndDelete(file)
            }
        }
    }

    companion object {
        const val DIR_SESSIONS = "sessions"
        const val STATE_FILE_NAME = "state.json"
        const val JOINED_FILE_NAME = "joined.m4a"
        private val SAFE_NAME_REGEX = Regex("^[A-Za-z0-9._-]+$")

        fun segmentFileName(index: Int): String = "segment_%03d.m4a".format(index)

        private fun isSafeName(name: String): Boolean =
            name.isNotEmpty() && !name.contains("..") && SAFE_NAME_REGEX.matches(name)
    }
}
