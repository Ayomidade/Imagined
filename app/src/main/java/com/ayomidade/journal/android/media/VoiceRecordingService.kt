package com.ayomidade.journal.android.media

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.ayomidade.journal.android.VeloraApplication
import com.ayomidade.journal.android.reminders.ReminderContract
import com.ayomidade.journal.android.reminders.ReminderNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Non-exported microphone foreground service that keeps long voice-note recordings running when
 * the screen turns off, the user switches apps, or the app locks. Started only after the user
 * taps Record on the visible recording sheet.
 */
class VoiceRecordingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickJob: Job? = null
    private var stateObserverJob: Job? = null
    private var noisyReceiverRegistered = false
    private var modeListenerRegistered = false
    private var lastPausedNotified: Boolean? = null

    private val container
        get() = (application as VeloraApplication).container

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                container.voiceRecorderController.pauseForInterruption()
                updateNotificationIfNeeded()
            }
        }
    }

    private val audioModeListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        AudioManager.OnModeChangedListener { mode ->
            if (isCallAudioMode(mode)) {
                container.voiceRecorderController.pauseForInterruption()
                updateNotificationIfNeeded()
            }
        }
    } else {
        null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val entryId = if (intent.hasExtra(EXTRA_ENTRY_ID)) {
                    intent.getLongExtra(EXTRA_ENTRY_ID, 0L)
                } else {
                    null
                }
                val draftKey = intent.getLongExtra(EXTRA_DRAFT_KEY, 0L)
                val isVaultNew = intent.getBooleanExtra(EXTRA_IS_VAULT_NEW, false)

                ReminderNotifications.ensureChannels(this)
                promoteToForeground(isPaused = false)
                registerInterruptionListeners()

                val started = container.voiceRecorderController.start(
                    targetEntryId = entryId,
                    targetDraftKey = draftKey,
                    isVaultNew = isVaultNew,
                )
                if (!started) {
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
                startTicker()
                observeRecorderState()
            }
            ACTION_PAUSE -> {
                container.voiceRecorderController.pause()
                updateNotificationIfNeeded()
            }
            ACTION_RESUME -> {
                container.voiceRecorderController.resume()
                updateNotificationIfNeeded()
            }
            ACTION_STOP -> {
                container.voiceRecorderController.stopAndSave()
                stopForegroundAndSelf()
            }
            ACTION_DISCARD -> {
                container.voiceRecorderController.cancelAndDiscard()
                stopForegroundAndSelf()
            }
            null -> {
                if (!container.voiceRecorderController.isRecordingActive) {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        unregisterInterruptionListeners()
        tickJob?.cancel()
        stateObserverJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startTicker() {
        tickJob?.cancel()
        tickJob = serviceScope.launch {
            while (isActive) {
                delay(TICK_INTERVAL_MS)
                container.voiceRecorderController.tick()
            }
        }
    }

    private fun observeRecorderState() {
        stateObserverJob?.cancel()
        stateObserverJob = serviceScope.launch {
            container.voiceRecorderController.state.collect { recState ->
                when (recState) {
                    is RecordingState.Active -> updateNotificationIfNeeded(recState.isPaused)
                    RecordingState.Idle,
                    is RecordingState.Completed,
                    is RecordingState.JoinFailed,
                    is RecordingState.Error,
                    -> stopForegroundAndSelf()
                }
            }
        }
    }

    private fun promoteToForeground(isPaused: Boolean) {
        val notification = buildNotification(isPaused = isPaused)
        lastPausedNotified = isPaused
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                ReminderContract.NOTIFICATION_ID_RECORDING,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } else {
            startForeground(ReminderContract.NOTIFICATION_ID_RECORDING, notification)
        }
    }

    private fun updateNotificationIfNeeded(pausedOverride: Boolean? = null) {
        val active = container.voiceRecorderController.state.value as? RecordingState.Active ?: return
        val isPaused = pausedOverride ?: active.isPaused
        if (lastPausedNotified == isPaused) return
        lastPausedNotified = isPaused
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(ReminderContract.NOTIFICATION_ID_RECORDING, buildNotification(isPaused = isPaused))
    }

    private fun buildNotification(isPaused: Boolean) = ReminderNotifications.buildRecordingNotification(
        context = this,
        isPaused = isPaused,
        pauseResumeIntent = servicePendingIntent(
            action = if (isPaused) ACTION_RESUME else ACTION_PAUSE,
            requestCode = ReminderContract.REQUEST_CODE_RECORDING_PAUSE,
        ),
        stopIntent = servicePendingIntent(
            action = ACTION_STOP,
            requestCode = ReminderContract.REQUEST_CODE_RECORDING_STOP,
        ),
        showPortrait = container.lastKnownShowNotificationPortrait,
    )

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, VoiceRecordingService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun registerInterruptionListeners() {
        if (!noisyReceiverRegistered) {
            ContextCompat.registerReceiver(
                this,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            noisyReceiverRegistered = true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !modeListenerRegistered && audioModeListener != null) {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager != null) {
                audioManager.addOnModeChangedListener(mainExecutor, audioModeListener)
                modeListenerRegistered = true
            }
        }
        serviceScope.launch {
            runCatching {
                val show = container.settingsRepository.settings.first().showNotificationPortrait
                container.lastKnownShowNotificationPortrait = show
            }
        }
    }

    private fun unregisterInterruptionListeners() {
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(noisyReceiver) }
            noisyReceiverRegistered = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && modeListenerRegistered) {
            val listener = audioModeListener
            if (listener != null) {
                val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                runCatching { audioManager?.removeOnModeChangedListener(listener) }
            }
            modeListenerRegistered = false
        }
    }

    private fun stopForegroundAndSelf() {
        unregisterInterruptionListeners()
        tickJob?.cancel()
        stateObserverJob?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val ACTION_START = "com.ayomidade.journal.android.media.action.RECORD_START"
        const val ACTION_PAUSE = "com.ayomidade.journal.android.media.action.RECORD_PAUSE"
        const val ACTION_RESUME = "com.ayomidade.journal.android.media.action.RECORD_RESUME"
        const val ACTION_STOP = "com.ayomidade.journal.android.media.action.RECORD_STOP"
        const val ACTION_DISCARD = "com.ayomidade.journal.android.media.action.RECORD_DISCARD"

        const val EXTRA_ENTRY_ID = "extra_entry_id"
        const val EXTRA_DRAFT_KEY = "extra_draft_key"
        const val EXTRA_IS_VAULT_NEW = "extra_is_vault_new"

        private const val TICK_INTERVAL_MS = 200L

        fun isCallAudioMode(mode: Int): Boolean =
            mode == AudioManager.MODE_RINGTONE ||
                mode == AudioManager.MODE_IN_CALL ||
                mode == AudioManager.MODE_IN_COMMUNICATION

        fun startRecording(
            context: Context,
            targetEntryId: Long?,
            targetDraftKey: Long,
            isVaultNew: Boolean,
        ) {
            val intent = Intent(context, VoiceRecordingService::class.java).apply {
                action = ACTION_START
                if (targetEntryId != null) {
                    putExtra(EXTRA_ENTRY_ID, targetEntryId)
                }
                putExtra(EXTRA_DRAFT_KEY, targetDraftKey)
                putExtra(EXTRA_IS_VAULT_NEW, isVaultNew)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, VoiceRecordingService::class.java).apply {
                this.action = action
            }
            runCatching { context.startService(intent) }
        }
    }
}
