package com.ayomidade.journal.android.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import com.ayomidade.journal.android.model.Attachment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlaybackState(
    val activeUuid: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isLoading: Boolean = false,
    val errorUuid: String? = null,
    val playbackSpeed: Float = 1f,
) {
    val speedLabel: String
        get() = VoiceNotePlayer.formatSpeedLabel(playbackSpeed)
}

/**
 * Single-instance voice note player backed by EncryptedMediaDataSource.
 * Streams decrypted audio in memory without writing plaintext files to disk,
 * supports random-access seeking, +/-15s skips, and speeds 0.75x to 2x,
 * and allows only one voice note to play at a time.
 */
class VoiceNotePlayer(
    context: Context,
    private val mediaStore: MediaStore,
    private val isBlockedByRecording: () -> Boolean = { false },
) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var player: MediaPlayer? = null
    private var dataSource: EncryptedMediaDataSource? = null
    private var focusRequest: AudioFocusRequest? = null
    private var prepareJob: Job? = null
    private var progressJob: Job? = null
    private var sessionToken: Long = 0L
    private var desiredSpeed: Float = 1f

    fun togglePlay(attachment: Attachment) {
        if (isBlockedByRecording()) {
            stop()
            return
        }
        val current = _state.value
        if (current.activeUuid == attachment.uuid && player != null && !current.isLoading) {
            val mp = player ?: return
            if (current.isPlaying) {
                pauseInternal()
            } else {
                if (requestFocus()) {
                    runCatching {
                        applySpeedInternal(mp, desiredSpeed, startIfPaused = true)
                        mp.start()
                        _state.value = current.copy(
                            isPlaying = true,
                            errorUuid = null,
                            playbackSpeed = desiredSpeed,
                        )
                        startProgressLoop()
                    }.onFailure {
                        stop()
                        _state.value = PlaybackState(errorUuid = attachment.uuid, playbackSpeed = desiredSpeed)
                    }
                }
            }
            return
        }

        if (attachment.isFileMissing) {
            stop()
            _state.value = PlaybackState(errorUuid = attachment.uuid, playbackSpeed = desiredSpeed)
            return
        }

        startNew(attachment)
    }

    fun seekTo(uuid: String, positionMs: Long) {
        val current = _state.value
        if (current.activeUuid != uuid || current.isLoading) return
        val mp = player ?: return
        val clamped = clampSeekPosition(positionMs, current.durationMs)
        runCatching {
            mp.seekTo(clamped, MediaPlayer.SEEK_CLOSEST_SYNC)
            _state.value = current.copy(positionMs = clamped)
        }.onFailure {
            runCatching {
                mp.seekTo(clamped.toInt())
                _state.value = current.copy(positionMs = clamped)
            }
        }
    }

    fun skipBy(uuid: String, deltaMs: Long) {
        val current = _state.value
        if (current.activeUuid != uuid || current.isLoading) return
        seekTo(uuid, computeSkipTarget(current.positionMs, deltaMs, current.durationMs))
    }

    fun cyclePlaybackSpeed() {
        setPlaybackSpeed(nextPlaybackSpeed(desiredSpeed))
    }

    fun setPlaybackSpeed(speed: Float) {
        val valid = normalizePlaybackSpeed(speed)
        desiredSpeed = valid
        val current = _state.value
        _state.value = current.copy(playbackSpeed = valid)
        val mp = player
        if (mp != null && current.isPlaying && !current.isLoading) {
            applySpeedInternal(mp, valid, startIfPaused = false)
        }
    }

    fun clearError(uuid: String) {
        if (_state.value.errorUuid == uuid) {
            _state.value = _state.value.copy(errorUuid = null)
        }
    }

    fun stop() {
        sessionToken++
        prepareJob?.cancel()
        prepareJob = null
        progressJob?.cancel()
        progressJob = null
        releasePlayer()
        abandonFocus()
        _state.value = PlaybackState(playbackSpeed = desiredSpeed)
    }

    private fun startNew(attachment: Attachment) {
        stop()
        val token = sessionToken
        val expectedDuration = attachment.durationMs ?: 0L
        _state.value = PlaybackState(
            activeUuid = attachment.uuid,
            isPlaying = false,
            positionMs = 0L,
            durationMs = expectedDuration,
            isLoading = true,
            errorUuid = null,
            playbackSpeed = desiredSpeed,
        )

        prepareJob = scope.launch {
            val prepared = withContext(Dispatchers.IO) {
                runCatching {
                    val source = mediaStore.openMediaDataSource(attachment.uuid)
                    val mp = MediaPlayer()
                    try {
                        mp.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build(),
                        )
                        mp.setDataSource(source)
                        mp.prepare()
                        mp to source
                    } catch (e: Exception) {
                        runCatching { mp.release() }
                        runCatching { source.close() }
                        throw e
                    }
                }
            }

            if (token != sessionToken || !isActive || isBlockedByRecording()) {
                prepared.getOrNull()?.let { (mp, src) ->
                    runCatching { mp.release() }
                    runCatching { src.close() }
                }
                if (isBlockedByRecording()) {
                    _state.value = PlaybackState(playbackSpeed = desiredSpeed)
                }
                return@launch
            }

            val pair = prepared.getOrNull()
            if (pair == null) {
                _state.value = PlaybackState(errorUuid = attachment.uuid, playbackSpeed = desiredSpeed)
                return@launch
            }

            val (mp, source) = pair
            player = mp
            dataSource = source
            val resolvedDuration = runCatching { mp.duration.toLong() }
                .getOrDefault(expectedDuration)
                .let { if (it > 0L) it else expectedDuration }

            mp.setOnCompletionListener {
                if (token == sessionToken) {
                    progressJob?.cancel()
                    abandonFocus()
                    _state.value = PlaybackState(
                        activeUuid = attachment.uuid,
                        isPlaying = false,
                        positionMs = 0L,
                        durationMs = resolvedDuration,
                        playbackSpeed = desiredSpeed,
                    )
                    runCatching { mp.seekTo(0) }
                }
            }
            mp.setOnErrorListener { _, _, _ ->
                if (token == sessionToken) {
                    stop()
                    _state.value = PlaybackState(errorUuid = attachment.uuid, playbackSpeed = desiredSpeed)
                }
                true
            }

            if (!requestFocus()) {
                _state.value = PlaybackState(
                    activeUuid = attachment.uuid,
                    isPlaying = false,
                    positionMs = 0L,
                    durationMs = resolvedDuration,
                    playbackSpeed = desiredSpeed,
                )
                return@launch
            }

            runCatching {
                mp.start()
                applySpeedInternal(mp, desiredSpeed, startIfPaused = false)
                _state.value = PlaybackState(
                    activeUuid = attachment.uuid,
                    isPlaying = true,
                    positionMs = 0L,
                    durationMs = resolvedDuration,
                    playbackSpeed = desiredSpeed,
                )
                startProgressLoop()
            }.onFailure {
                stop()
                _state.value = PlaybackState(errorUuid = attachment.uuid, playbackSpeed = desiredSpeed)
            }
        }
    }

    private fun applySpeedInternal(mp: MediaPlayer, speed: Float, startIfPaused: Boolean) {
        if (speed == 1f && !startIfPaused) {
            runCatching {
                val params = mp.playbackParams ?: PlaybackParams()
                mp.playbackParams = params.setSpeed(1f)
            }
            return
        }
        runCatching {
            val params = (mp.playbackParams ?: PlaybackParams()).setSpeed(speed)
            mp.playbackParams = params
        }
    }

    private fun pauseInternal() {
        val mp = player ?: return
        progressJob?.cancel()
        progressJob = null
        runCatching { mp.pause() }
        abandonFocus()
        val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(_state.value.positionMs)
        _state.value = _state.value.copy(isPlaying = false, positionMs = pos)
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val mp = player ?: break
                val current = _state.value
                if (!current.isPlaying) break
                val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(current.positionMs)
                _state.value = current.copy(positionMs = pos.coerceIn(0L, current.durationMs.coerceAtLeast(pos)))
                delay(PROGRESS_POLL_MS)
            }
        }
    }

    private fun requestFocus(): Boolean {
        val manager = audioManager ?: return true
        abandonFocus()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setOnAudioFocusChangeListener { change ->
                scope.launch {
                    when (change) {
                        AudioManager.AUDIOFOCUS_LOSS -> stop()
                        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                            if (_state.value.isPlaying) pauseInternal()
                        }
                    }
                }
            }
            .build()
        focusRequest = req
        return manager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        val req = focusRequest ?: return
        focusRequest = null
        runCatching { audioManager?.abandonAudioFocusRequest(req) }
    }

    private fun releasePlayer() {
        val mp = player
        val src = dataSource
        player = null
        dataSource = null
        runCatching { mp?.stop() }
        runCatching { mp?.reset() }
        runCatching { mp?.release() }
        runCatching { src?.close() }
    }

    companion object {
        private const val PROGRESS_POLL_MS = 150L
        const val SKIP_INTERVAL_MS = 15_000L
        val SUPPORTED_SPEEDS: List<Float> = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

        fun clampSeekPosition(positionMs: Long, durationMs: Long): Long =
            positionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))

        fun computeSkipTarget(positionMs: Long, deltaMs: Long, durationMs: Long): Long =
            clampSeekPosition(positionMs + deltaMs, durationMs)

        fun normalizePlaybackSpeed(speed: Float): Float =
            SUPPORTED_SPEEDS.minByOrNull { kotlin.math.abs(it - speed) } ?: 1f

        fun nextPlaybackSpeed(currentSpeed: Float): Float {
            val normalized = normalizePlaybackSpeed(currentSpeed)
            val idx = SUPPORTED_SPEEDS.indexOf(normalized)
            return SUPPORTED_SPEEDS[(idx + 1) % SUPPORTED_SPEEDS.size]
        }

        fun formatSpeedLabel(speed: Float): String = when (normalizePlaybackSpeed(speed)) {
            0.75f -> "0.75x"
            1f -> "1x"
            1.25f -> "1.25x"
            1.5f -> "1.5x"
            2f -> "2x"
            else -> "1x"
        }
    }
}
