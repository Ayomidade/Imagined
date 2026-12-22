package com.ayomidade.journal.android.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

interface RecorderBackend {
    fun start(outputFile: File)
    fun setNextOutputFile(nextFile: File): Boolean = false
    fun setOnNextOutputFileStarted(listener: () -> Unit) = Unit
    fun pause()
    fun resume()
    fun stop()
    fun release()
    fun maxAmplitude(): Int
}

class AndroidMediaRecorderBackend(private val context: Context) : RecorderBackend {
    private var recorder: MediaRecorder? = null
    private var onNextOutputStarted: (() -> Unit)? = null

    override fun start(outputFile: File) {
        release()
        val instance = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        try {
            instance.setAudioSource(MediaRecorder.AudioSource.MIC)
            instance.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            instance.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            instance.setAudioChannels(MediaLimits.AUDIO_CHANNELS)
            instance.setAudioSamplingRate(MediaLimits.AUDIO_SAMPLE_RATE_HZ)
            instance.setAudioEncodingBitRate(MediaLimits.AUDIO_BITRATE_BPS)
            // Roll cleanly onto the next segment file every 5 minutes using setNextOutputFile.
            instance.setMaxDuration(MediaLimits.AUDIO_SEGMENT_DURATION_MS.toInt())
            instance.setMaxFileSize(MediaLimits.MAX_AUDIO_BYTES)
            instance.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_NEXT_OUTPUT_FILE_STARTED) {
                    onNextOutputStarted?.invoke()
                }
            }
            instance.setOutputFile(outputFile.absolutePath)
            instance.prepare()
            instance.start()
            recorder = instance
        } catch (e: Exception) {
            runCatching { instance.reset() }
            runCatching { instance.release() }
            throw e
        }
    }

    override fun setNextOutputFile(nextFile: File): Boolean {
        val current = recorder ?: return false
        return runCatching {
            current.setNextOutputFile(nextFile)
            true
        }.getOrDefault(false)
    }

    override fun setOnNextOutputFileStarted(listener: () -> Unit) {
        onNextOutputStarted = listener
    }

    override fun pause() {
        recorder?.pause()
    }

    override fun resume() {
        recorder?.resume()
    }

    override fun stop() {
        recorder?.stop()
    }

    override fun release() {
        val current = recorder ?: return
        recorder = null
        runCatching { current.setOnInfoListener(null) }
        runCatching { current.reset() }
        runCatching { current.release() }
    }

    override fun maxAmplitude(): Int {
        return runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
    }
}

sealed interface RecordingState {
    data object Idle : RecordingState
    data class Active(
        val elapsedMs: Long,
        val isPaused: Boolean,
        val isWarning: Boolean,
        val amplitude: Float,
        val sessionId: String? = null,
        val targetEntryId: Long? = null,
        val targetDraftKey: Long = 0L,
        val isVaultNew: Boolean = false,
        val pausedByInterruption: Boolean = false,
    ) : RecordingState

    data class Completed(
        val file: File,
        val durationMs: Long,
        val wasInterrupted: Boolean,
        val reachedLimit: Boolean,
        val lowSpaceStopped: Boolean = false,
        val sessionId: String? = null,
        val targetEntryId: Long? = null,
        val targetDraftKey: Long = 0L,
        val isVaultNew: Boolean = false,
    ) : RecordingState

    data class JoinFailed(
        val sessionId: String,
        val durationMs: Long,
    ) : RecordingState

    data class Error(val isLowSpace: Boolean = false) : RecordingState
}

/**
 * Coordinates voice-note recording into crash-safe 5-minute rolling private cache segments
 * (mono AAC at 16 kHz / 32 kbps, ~15 MB/hour). Enforces the 60-minute limit with a 55:00 warning,
 * checks free space (>= 100 MB to start, < 50 MB stops and saves), pauses on audio focus loss,
 * phone calls, or headset changes, and joins segments losslessly on stop.
 */
class VoiceNoteRecorderController(
    private val mediaStore: MediaStore,
    private val backendFactory: () -> RecorderBackend,
    private val elapsedRealtimeProvider: () -> Long = SystemClock::elapsedRealtime,
    private val wallClockProvider: () -> Long = System::currentTimeMillis,
    private val requestAudioFocus: (onFocusLost: () -> Unit) -> Boolean = { true },
    private val abandonAudioFocus: () -> Unit = {},
    private val segmentStore: AudioSegmentStore? = null,
    private val segmentJoiner: SegmentJoiner = MediaMuxerSegmentJoiner(),
    private val onStopPlayback: () -> Unit = {},
    private val freeSpaceCheckIntervalMs: Long = DEFAULT_SPACE_CHECK_INTERVAL_MS,
) {
    private val _state = MutableStateFlow<RecordingState>(RecordingState.Idle)
    val state: StateFlow<RecordingState> = _state.asStateFlow()

    private val _isSheetVisible = MutableStateFlow(false)
    val isSheetVisible: StateFlow<Boolean> = _isSheetVisible.asStateFlow()

    fun setSheetVisible(visible: Boolean) {
        _isSheetVisible.value = visible
    }

    private val lock = Any()
    private var backend: RecorderBackend? = null
    private var currentFile: File? = null
    private var currentSession: RecordingSessionState? = null
    private var queuedNextSegmentFile: File? = null
    private var accumulatedActiveMs: Long = 0L
    private var segmentStartedAtMs: Long? = null
    private var lastSpaceCheckMs: Long = 0L
    private var isPaused: Boolean = false
    private var pausedByInterruption: Boolean = false

    val isRecordingActive: Boolean
        get() = _state.value is RecordingState.Active

    val activeSessionId: String?
        get() = synchronized(lock) { currentSession?.sessionId }

    fun start(
        targetEntryId: Long? = null,
        targetDraftKey: Long = 0L,
        isVaultNew: Boolean = false,
    ): Boolean = synchronized(lock) {
        if (_state.value is RecordingState.Active) return true
        if (mediaStore.getFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_BYTES ||
            mediaStore.getCacheFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_BYTES
        ) {
            _state.value = RecordingState.Error(isLowSpace = true)
            return false
        }

        // Recording and playback are strictly mutually exclusive.
        onStopPlayback()

        val focusGranted = requestAudioFocus { pauseForInterruption() }
        if (!focusGranted) {
            _state.value = RecordingState.Error(isLowSpace = false)
            return false
        }

        val session = segmentStore?.createSession(
            targetEntryId = targetEntryId,
            targetDraftKey = targetDraftKey,
            isVaultNew = isVaultNew,
            startedAtUtcMs = wallClockProvider(),
        )
        val file = if (session != null && segmentStore != null) {
            segmentStore.segmentFile(session.sessionId, session.segmentFileNames.first())
        } else {
            mediaStore.createAudioTempFile()
        }

        val instance = backendFactory()
        try {
            instance.setOnNextOutputFileStarted {
                onNextSegmentStarted()
            }
            instance.start(file)
            backend = instance
            currentFile = file
            currentSession = session
            queuedNextSegmentFile = null
            accumulatedActiveMs = 0L
            segmentStartedAtMs = elapsedRealtimeProvider()
            lastSpaceCheckMs = segmentStartedAtMs ?: 0L
            isPaused = false
            pausedByInterruption = false

            if (session != null) {
                prepareNextSegmentLocked(instance, session)
            }

            _state.value = RecordingState.Active(
                elapsedMs = 0L,
                isPaused = false,
                isWarning = false,
                amplitude = 0f,
                sessionId = session?.sessionId,
                targetEntryId = targetEntryId,
                targetDraftKey = targetDraftKey,
                isVaultNew = isVaultNew,
                pausedByInterruption = false,
            )
            true
        } catch (_: Exception) {
            runCatching { instance.release() }
            abandonAudioFocus()
            if (session != null && segmentStore != null) {
                segmentStore.overwriteAndDeleteSession(session.sessionId)
            } else {
                mediaStore.overwriteAndDelete(file)
            }
            currentSession = null
            queuedNextSegmentFile = null
            _state.value = RecordingState.Error(isLowSpace = false)
            false
        }
    }

    fun pause() = synchronized(lock) {
        pauseInternalLocked(byInterruption = false)
    }

    /** Pauses recording due to phone call, audio focus loss, or headset change without discarding audio. */
    fun pauseForInterruption() = synchronized(lock) {
        pauseInternalLocked(byInterruption = true)
    }

    private fun pauseInternalLocked(byInterruption: Boolean) {
        val current = _state.value as? RecordingState.Active ?: return
        if (current.isPaused) {
            if (byInterruption && !current.pausedByInterruption) {
                pausedByInterruption = true
                _state.value = current.copy(pausedByInterruption = true)
            }
            return
        }
        val startedAt = segmentStartedAtMs
        if (startedAt != null) {
            accumulatedActiveMs += (elapsedRealtimeProvider() - startedAt).coerceAtLeast(0L)
        }
        segmentStartedAtMs = null
        isPaused = true
        pausedByInterruption = byInterruption
        runCatching { backend?.pause() }
        val elapsed = accumulatedActiveMs.coerceAtMost(MediaLimits.MAX_AUDIO_DURATION_MS)
        persistSessionLocked(elapsed, RecordingSessionStatus.PAUSED)
        _state.value = current.copy(
            elapsedMs = elapsed,
            isPaused = true,
            isWarning = elapsed >= MediaLimits.AUDIO_WARNING_DURATION_MS,
            amplitude = 0f,
            pausedByInterruption = byInterruption,
        )
    }

    fun resume() = synchronized(lock) {
        val current = _state.value as? RecordingState.Active ?: return
        if (!current.isPaused) return
        if (mediaStore.getFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_DURING_RECORDING_BYTES ||
            mediaStore.getCacheFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_DURING_RECORDING_BYTES
        ) {
            stopAndSaveLocked(
                wasInterrupted = false,
                reachedLimit = false,
                lowSpaceStopped = true,
                overrideDurationMs = null,
            )
            return
        }
        onStopPlayback()
        val focusGranted = requestAudioFocus { pauseForInterruption() }
        if (!focusGranted) return
        try {
            backend?.resume()
            segmentStartedAtMs = elapsedRealtimeProvider()
            isPaused = false
            pausedByInterruption = false
            val elapsed = accumulatedActiveMs.coerceAtMost(MediaLimits.MAX_AUDIO_DURATION_MS)
            persistSessionLocked(elapsed, RecordingSessionStatus.RECORDING)
            _state.value = current.copy(
                elapsedMs = elapsed,
                isPaused = false,
                isWarning = elapsed >= MediaLimits.AUDIO_WARNING_DURATION_MS,
                amplitude = 0f,
                pausedByInterruption = false,
            )
        } catch (_: Exception) {
            stopAndSaveLocked(
                wasInterrupted = true,
                reachedLimit = false,
                lowSpaceStopped = false,
                overrideDurationMs = null,
            )
        }
    }

    fun tick() = synchronized(lock) {
        val current = _state.value as? RecordingState.Active ?: return
        if (current.isPaused || isPaused) return

        val now = elapsedRealtimeProvider()
        val elapsed = computeElapsedMsLocked(now)

        if (elapsed >= MediaLimits.MAX_AUDIO_DURATION_MS) {
            stopAndSaveLocked(
                wasInterrupted = false,
                reachedLimit = true,
                lowSpaceStopped = false,
                overrideDurationMs = MediaLimits.MAX_AUDIO_DURATION_MS,
            )
            return
        }

        if (now - lastSpaceCheckMs >= freeSpaceCheckIntervalMs) {
            lastSpaceCheckMs = now
            if (mediaStore.getFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_DURING_RECORDING_BYTES ||
                mediaStore.getCacheFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_DURING_RECORDING_BYTES
            ) {
                stopAndSaveLocked(
                    wasInterrupted = false,
                    reachedLimit = false,
                    lowSpaceStopped = true,
                    overrideDurationMs = elapsed,
                )
                return
            }
            // Keep persisted elapsed time fresh so crash recovery has an accurate duration estimate.
            persistSessionLocked(elapsed, RecordingSessionStatus.RECORDING)
        }

        val amp = ((backend?.maxAmplitude() ?: 0).toFloat() / MAX_AMPLITUDE).coerceIn(0f, 1f)
        _state.value = current.copy(
            elapsedMs = elapsed,
            isPaused = false,
            isWarning = elapsed >= MediaLimits.AUDIO_WARNING_DURATION_MS,
            amplitude = amp,
            pausedByInterruption = false,
        )
    }

    fun stopAndSave() = synchronized(lock) {
        stopAndSaveLocked(
            wasInterrupted = false,
            reachedLimit = false,
            lowSpaceStopped = false,
            overrideDurationMs = null,
        )
    }

    fun handleBackgroundInterruption() = synchronized(lock) {
        if (_state.value is RecordingState.Active) {
            stopAndSaveLocked(
                wasInterrupted = true,
                reachedLimit = false,
                lowSpaceStopped = false,
                overrideDurationMs = null,
            )
        }
    }

    fun cancelAndDiscard() = synchronized(lock) {
        val instance = backend
        val file = currentFile
        val session = currentSession
        backend = null
        currentFile = null
        currentSession = null
        queuedNextSegmentFile = null
        segmentStartedAtMs = null
        accumulatedActiveMs = 0L
        isPaused = false
        pausedByInterruption = false
        if (instance != null) {
            runCatching { instance.stop() }
            runCatching { instance.release() }
        }
        abandonAudioFocus()
        if (session != null && segmentStore != null) {
            segmentStore.overwriteAndDeleteSession(session.sessionId)
        } else if (file != null) {
            mediaStore.overwriteAndDelete(file)
        }
        _state.value = RecordingState.Idle
    }

    fun consumeResult() = synchronized(lock) {
        if (_state.value is RecordingState.Completed ||
            _state.value is RecordingState.Error ||
            _state.value is RecordingState.JoinFailed
        ) {
            _state.value = RecordingState.Idle
        }
    }

    private fun onNextSegmentStarted() = synchronized(lock) {
        val instance = backend ?: return
        val session = currentSession ?: return
        val store = segmentStore ?: return
        val switchedTo = queuedNextSegmentFile ?: return
        currentFile = switchedTo
        queuedNextSegmentFile = null
        val elapsed = computeElapsedMsLocked()
        val updated = session.copy(accumulatedActiveMs = elapsed)
        currentSession = updated
        runCatching { store.writeState(updated) }
        if (elapsed + MediaLimits.AUDIO_SEGMENT_DURATION_MS <= MediaLimits.MAX_AUDIO_DURATION_MS + 60_000L) {
            prepareNextSegmentLocked(instance, updated)
        }
    }

    private fun prepareNextSegmentLocked(instance: RecorderBackend, session: RecordingSessionState) {
        val store = segmentStore ?: return
        val (updated, nextFile) = store.createNextSegmentFile(session)
        val queued = instance.setNextOutputFile(nextFile)
        if (queued) {
            currentSession = updated
            queuedNextSegmentFile = nextFile
        } else {
            // Roll back segment metadata if backend does not support setNextOutputFile.
            runCatching { store.writeState(session) }
            runCatching { nextFile.delete() }
        }
    }

    private fun persistSessionLocked(elapsedMs: Long, status: RecordingSessionStatus) {
        val session = currentSession ?: return
        val store = segmentStore ?: return
        val updated = session.copy(
            accumulatedActiveMs = elapsedMs,
            status = status.name,
        )
        currentSession = updated
        runCatching { store.writeState(updated) }
    }

    private fun stopAndSaveLocked(
        wasInterrupted: Boolean,
        reachedLimit: Boolean,
        lowSpaceStopped: Boolean,
        overrideDurationMs: Long?,
    ) {
        if (_state.value !is RecordingState.Active) return
        val duration = (overrideDurationMs ?: computeElapsedMsLocked())
            .coerceIn(0L, MediaLimits.MAX_AUDIO_DURATION_MS)
        val instance = backend
        val file = currentFile
        val session = currentSession
        backend = null
        currentFile = null
        currentSession = null
        queuedNextSegmentFile = null
        segmentStartedAtMs = null
        accumulatedActiveMs = 0L
        isPaused = false
        pausedByInterruption = false

        var stopSucceeded = true
        if (instance != null) {
            try {
                instance.stop()
            } catch (_: Exception) {
                stopSucceeded = false
            } finally {
                runCatching { instance.release() }
            }
        }
        abandonAudioFocus()

        if (session != null && segmentStore != null) {
            val validSegments = segmentStore.listValidSegments(session)
            if (validSegments.isEmpty()) {
                segmentStore.overwriteAndDeleteSession(session.sessionId)
                _state.value = if (wasInterrupted) RecordingState.Idle else RecordingState.Error(isLowSpace = lowSpaceStopped)
                return
            }
            val joinedFile = segmentStore.joinedOutputFile(session.sessionId)
            try {
                val muxedDuration = segmentJoiner.joinSegments(validSegments, joinedFile)
                val finalDuration = if (duration > 0L) {
                    duration.coerceIn(1L, MediaLimits.MAX_AUDIO_DURATION_MS)
                } else {
                    muxedDuration.coerceIn(1L, MediaLimits.MAX_AUDIO_DURATION_MS)
                }
                val readyState = session.copy(
                    accumulatedActiveMs = finalDuration,
                    status = RecordingSessionStatus.READY.name,
                    joinedFileName = joinedFile.name,
                    lowSpaceStopped = lowSpaceStopped,
                    reachedLimit = reachedLimit,
                    wasInterrupted = wasInterrupted,
                )
                segmentStore.writeState(readyState)
                segmentStore.overwriteAndDeleteSegmentsOnly(session)
                _state.value = RecordingState.Completed(
                    file = joinedFile,
                    durationMs = finalDuration,
                    wasInterrupted = wasInterrupted,
                    reachedLimit = reachedLimit,
                    lowSpaceStopped = lowSpaceStopped,
                    sessionId = session.sessionId,
                    targetEntryId = session.targetEntryId,
                    targetDraftKey = session.targetDraftKey,
                    isVaultNew = session.isVaultNew,
                )
            } catch (_: Exception) {
                // Keep all segment files intact so next launch can retry joining.
                val needsJoin = session.copy(
                    accumulatedActiveMs = duration.coerceAtLeast(1L),
                    status = RecordingSessionStatus.NEEDS_JOIN.name,
                    lowSpaceStopped = lowSpaceStopped,
                    reachedLimit = reachedLimit,
                    wasInterrupted = wasInterrupted,
                )
                runCatching { segmentStore?.writeState(needsJoin) }
                _state.value = RecordingState.JoinFailed(
                    sessionId = session.sessionId,
                    durationMs = duration.coerceAtLeast(1L),
                )
            }
            return
        }

        if (!stopSucceeded || file == null || !file.exists() || file.length() <= 0L) {
            if (file != null) mediaStore.overwriteAndDelete(file)
            _state.value = if (wasInterrupted) RecordingState.Idle else RecordingState.Error(isLowSpace = lowSpaceStopped)
            return
        }

        _state.value = RecordingState.Completed(
            file = file,
            durationMs = duration.coerceAtLeast(1L),
            wasInterrupted = wasInterrupted,
            reachedLimit = reachedLimit,
            lowSpaceStopped = lowSpaceStopped,
        )
    }

    private fun computeElapsedMsLocked(nowMs: Long = elapsedRealtimeProvider()): Long {
        val startedAt = segmentStartedAtMs ?: return accumulatedActiveMs
        return accumulatedActiveMs + (nowMs - startedAt).coerceAtLeast(0L)
    }

    companion object {
        private const val MAX_AMPLITUDE = 32_767f
        const val DEFAULT_SPACE_CHECK_INTERVAL_MS = 2_000L

        fun create(
            context: Context,
            mediaStore: MediaStore,
            segmentStore: AudioSegmentStore? = mediaStore.audioSegmentStore,
            onStopPlayback: () -> Unit = {},
        ): VoiceNoteRecorderController {
            val appContext = context.applicationContext
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            var activeRequest: AudioFocusRequest? = null
            return VoiceNoteRecorderController(
                mediaStore = mediaStore,
                backendFactory = { AndroidMediaRecorderBackend(appContext) },
                requestAudioFocus = { onLost ->
                    if (audioManager == null) return@VoiceNoteRecorderController true
                    val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build(),
                        )
                        .setOnAudioFocusChangeListener { change ->
                            if (change == AudioManager.AUDIOFOCUS_LOSS ||
                                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
                                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
                            ) {
                                onLost()
                            }
                        }
                        .build()
                    activeRequest = req
                    audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                },
                abandonAudioFocus = {
                    val req = activeRequest
                    activeRequest = null
                    if (req != null) {
                        runCatching { audioManager?.abandonAudioFocusRequest(req) }
                    }
                },
                segmentStore = segmentStore,
                onStopPlayback = onStopPlayback,
            )
        }
    }
}
