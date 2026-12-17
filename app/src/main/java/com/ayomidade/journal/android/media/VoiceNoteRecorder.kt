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
    fun pause()
    fun resume()
    fun stop()
    fun release()
    fun maxAmplitude(): Int
}

class AndroidMediaRecorderBackend(private val context: Context) : RecorderBackend {
    private var recorder: MediaRecorder? = null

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
            instance.setAudioChannels(1)
            instance.setAudioSamplingRate(44_100)
            instance.setAudioEncodingBitRate(64_000)
            instance.setMaxDuration(MediaLimits.MAX_AUDIO_DURATION_MS.toInt() + 1_000)
            instance.setMaxFileSize(MediaLimits.MAX_AUDIO_BYTES)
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
    ) : RecordingState

    data class Completed(
        val file: File,
        val durationMs: Long,
        val wasInterrupted: Boolean,
        val reachedLimit: Boolean,
    ) : RecordingState

    data class Error(val isLowSpace: Boolean = false) : RecordingState
}

/**
 * Coordinates voice-note recording into a short-lived private cache file (AAC in MPEG-4),
 * enforces the 2-minute limit with a 1:45 warning, excludes paused intervals, and stops and saves
 * cleanly if interrupted by audio focus loss or backgrounding.
 */
class VoiceNoteRecorderController(
    private val mediaStore: MediaStore,
    private val backendFactory: () -> RecorderBackend,
    private val elapsedRealtimeProvider: () -> Long = SystemClock::elapsedRealtime,
    private val requestAudioFocus: (onFocusLost: () -> Unit) -> Boolean = { true },
    private val abandonAudioFocus: () -> Unit = {},
) {
    private val _state = MutableStateFlow<RecordingState>(RecordingState.Idle)
    val state: StateFlow<RecordingState> = _state.asStateFlow()

    private val lock = Any()
    private var backend: RecorderBackend? = null
    private var currentFile: File? = null
    private var accumulatedActiveMs: Long = 0L
    private var segmentStartedAtMs: Long? = null
    private var isPaused: Boolean = false

    fun start(): Boolean = synchronized(lock) {
        if (_state.value is RecordingState.Active) return true
        if (mediaStore.getFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_BYTES ||
            mediaStore.getCacheFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_BYTES
        ) {
            _state.value = RecordingState.Error(isLowSpace = true)
            return false
        }
        val focusGranted = requestAudioFocus { handleBackgroundInterruption() }
        if (!focusGranted) {
            _state.value = RecordingState.Error(isLowSpace = false)
            return false
        }
        val file = mediaStore.createAudioTempFile()
        val instance = backendFactory()
        try {
            instance.start(file)
            backend = instance
            currentFile = file
            accumulatedActiveMs = 0L
            segmentStartedAtMs = elapsedRealtimeProvider()
            isPaused = false
            _state.value = RecordingState.Active(
                elapsedMs = 0L,
                isPaused = false,
                isWarning = false,
                amplitude = 0f,
            )
            true
        } catch (_: Exception) {
            runCatching { instance.release() }
            abandonAudioFocus()
            mediaStore.overwriteAndDelete(file)
            _state.value = RecordingState.Error(isLowSpace = false)
            false
        }
    }

    fun pause() = synchronized(lock) {
        val current = _state.value as? RecordingState.Active ?: return
        if (current.isPaused) return
        val startedAt = segmentStartedAtMs
        if (startedAt != null) {
            accumulatedActiveMs += (elapsedRealtimeProvider() - startedAt).coerceAtLeast(0L)
        }
        segmentStartedAtMs = null
        isPaused = true
        runCatching { backend?.pause() }
        val elapsed = accumulatedActiveMs.coerceAtMost(MediaLimits.MAX_AUDIO_DURATION_MS)
        _state.value = RecordingState.Active(
            elapsedMs = elapsed,
            isPaused = true,
            isWarning = elapsed >= MediaLimits.AUDIO_WARNING_DURATION_MS,
            amplitude = 0f,
        )
    }

    fun resume() = synchronized(lock) {
        val current = _state.value as? RecordingState.Active ?: return
        if (!current.isPaused) return
        try {
            backend?.resume()
            segmentStartedAtMs = elapsedRealtimeProvider()
            isPaused = false
            val elapsed = accumulatedActiveMs.coerceAtMost(MediaLimits.MAX_AUDIO_DURATION_MS)
            _state.value = RecordingState.Active(
                elapsedMs = elapsed,
                isPaused = false,
                isWarning = elapsed >= MediaLimits.AUDIO_WARNING_DURATION_MS,
                amplitude = 0f,
            )
        } catch (_: Exception) {
            stopAndSaveLocked(wasInterrupted = true, reachedLimit = false, overrideDurationMs = null)
        }
    }

    fun tick() = synchronized(lock) {
        val current = _state.value as? RecordingState.Active ?: return
        if (current.isPaused || isPaused) return
        val elapsed = computeElapsedMsLocked()
        if (elapsed >= MediaLimits.MAX_AUDIO_DURATION_MS) {
            stopAndSaveLocked(
                wasInterrupted = false,
                reachedLimit = true,
                overrideDurationMs = MediaLimits.MAX_AUDIO_DURATION_MS,
            )
            return
        }
        val amp = ((backend?.maxAmplitude() ?: 0).toFloat() / MAX_AMPLITUDE).coerceIn(0f, 1f)
        _state.value = RecordingState.Active(
            elapsedMs = elapsed,
            isPaused = false,
            isWarning = elapsed >= MediaLimits.AUDIO_WARNING_DURATION_MS,
            amplitude = amp,
        )
    }

    fun stopAndSave() = synchronized(lock) {
        stopAndSaveLocked(wasInterrupted = false, reachedLimit = false, overrideDurationMs = null)
    }

    fun handleBackgroundInterruption() = synchronized(lock) {
        if (_state.value is RecordingState.Active) {
            stopAndSaveLocked(wasInterrupted = true, reachedLimit = false, overrideDurationMs = null)
        }
    }

    fun cancelAndDiscard() = synchronized(lock) {
        val instance = backend
        val file = currentFile
        backend = null
        currentFile = null
        segmentStartedAtMs = null
        accumulatedActiveMs = 0L
        isPaused = false
        if (instance != null) {
            runCatching { instance.stop() }
            runCatching { instance.release() }
        }
        abandonAudioFocus()
        if (file != null) {
            mediaStore.overwriteAndDelete(file)
        }
        _state.value = RecordingState.Idle
    }

    fun consumeResult() = synchronized(lock) {
        if (_state.value is RecordingState.Completed || _state.value is RecordingState.Error) {
            _state.value = RecordingState.Idle
        }
    }

    private fun stopAndSaveLocked(
        wasInterrupted: Boolean,
        reachedLimit: Boolean,
        overrideDurationMs: Long?,
    ) {
        if (_state.value !is RecordingState.Active) return
        val duration = (overrideDurationMs ?: computeElapsedMsLocked())
            .coerceIn(0L, MediaLimits.MAX_AUDIO_DURATION_MS)
        val instance = backend
        val file = currentFile
        backend = null
        currentFile = null
        segmentStartedAtMs = null
        accumulatedActiveMs = 0L
        isPaused = false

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

        if (!stopSucceeded || file == null || !file.exists() || file.length() <= 0L) {
            if (file != null) mediaStore.overwriteAndDelete(file)
            _state.value = if (wasInterrupted) RecordingState.Idle else RecordingState.Error(isLowSpace = false)
            return
        }

        _state.value = RecordingState.Completed(
            file = file,
            durationMs = duration.coerceAtLeast(1L),
            wasInterrupted = wasInterrupted,
            reachedLimit = reachedLimit,
        )
    }

    private fun computeElapsedMsLocked(): Long {
        val startedAt = segmentStartedAtMs ?: return accumulatedActiveMs
        return accumulatedActiveMs + (elapsedRealtimeProvider() - startedAt).coerceAtLeast(0L)
    }

    companion object {
        private const val MAX_AMPLITUDE = 32_767f

        fun create(context: Context, mediaStore: MediaStore): VoiceNoteRecorderController {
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
                                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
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
            )
        }
    }
}
