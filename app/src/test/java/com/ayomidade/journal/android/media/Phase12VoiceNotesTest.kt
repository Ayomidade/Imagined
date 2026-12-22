package com.ayomidade.journal.android.media

import android.app.Notification
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import androidx.core.app.NotificationCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.backup.BackupCrypto
import com.ayomidade.journal.android.backup.BackupManager
import com.ayomidade.journal.android.backup.RestoreMode
import com.ayomidade.journal.android.backup.SafetySnapshotStore
import com.ayomidade.journal.android.backup.SnapshotKeyUnwrapper
import com.ayomidade.journal.android.backup.SnapshotKeyWrapper
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.export.MarkdownExporter
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.reminders.ReminderNotifications
import com.ayomidade.journal.android.security.PrivacyProofInspector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class Phase12VoiceNotesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var baseContext: Context
    private val scopes = mutableListOf<CoroutineScope>()
    private val databases = mutableListOf<JournalDatabase>()
    private val random = SecureRandom()
    private val fastCrypto = BackupCrypto(
        defaultIterations = 200,
        minIterations = 200,
        defaultChunkSize = 65_536,
    )

    private data class Device(
        val wrappedContext: Context,
        val database: JournalDatabase,
        val journalRepo: JournalRepository,
        val attachmentRepo: AttachmentRepository,
        val mediaStore: MediaStore,
        val settings: SettingsRepository,
        val manager: BackupManager,
    )

    @Before
    fun setUp() {
        baseContext = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        databases.forEach { runCatching { it.close() } }
        scopes.forEach { it.cancel() }
        databases.clear()
        scopes.clear()
    }

    private fun newDevice(
        freeSpaceProvider: () -> Long = { 4L * 1024L * 1024L * 1024L },
        clock: () -> Long = { 1_750_000_000_000L },
    ): Device {
        val noBackup = tempFolder.newFolder("nb_${System.nanoTime()}")
        val cache = tempFolder.newFolder("c_${System.nanoTime()}")
        val wrapped = object : ContextWrapper(baseContext) {
            override fun getNoBackupFilesDir(): File = noBackup
            override fun getCacheDir(): File = cache
            override fun getApplicationContext(): Context = this
        }
        val wrapSecret = ByteArray(32).also(random::nextBytes)
        val db = JournalDatabase.buildInMemory(wrapped).also(databases::add)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also(scopes::add)
        val dsFile = File(tempFolder.root, "settings_${UUID.randomUUID()}.preferences_pb")
        val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { dsFile })
        val keyManager = MediaKeyManager(
            context = wrapped,
            wrapKey = { plain, aad -> wrapAes(wrapSecret, plain, aad) },
            unwrapKey = { payload, aad -> unwrapAes(wrapSecret, payload, aad) },
        )
        val mediaStore = MediaStore(
            context = wrapped,
            keyManager = keyManager,
            chunkSize = 65_536,
            freeSpaceProvider = freeSpaceProvider,
        )
        val bitmapCache = MediaBitmapCache(mediaStore)
        val attachmentRepo = AttachmentRepository(
            context = wrapped,
            database = db,
            mediaStore = mediaStore,
            bitmapCache = bitmapCache,
            ioDispatcher = Dispatchers.Unconfined,
            clockMillis = clock,
        )
        val journalRepo = JournalRepository(
            database = db,
            onAttachmentsPurged = { uuids -> attachmentRepo.purgeFiles(uuids) },
            clockMillis = clock,
        )
        val snapshotStore = SafetySnapshotStore(
            snapshotFile = File(noBackup, "safety_snapshot.bin"),
            wrapKey = SnapshotKeyWrapper { plain, aad -> wrapAes(wrapSecret, plain, aad) },
            unwrapKey = SnapshotKeyUnwrapper { payload, aad -> unwrapAes(wrapSecret, payload, aad) },
        )
        val manager = BackupManager(
            context = wrapped,
            database = db,
            settingsRepository = settings,
            crypto = fastCrypto,
            safetySnapshotStore = snapshotStore,
            mediaStore = mediaStore,
            attachmentRepository = attachmentRepo,
            mediaBitmapCache = bitmapCache,
            appVersion = "1.0-test",
            ioDispatcher = Dispatchers.Unconfined,
            clockMillis = clock,
            todayProvider = { CalendarDate(2026, 12, 21) },
        )
        return Device(wrapped, db, journalRepo, attachmentRepo, mediaStore, settings, manager)
    }

    @Test
    fun limits_reflectSixtyMinutesTwentyFiveMbAndMonoAacEstimate() {
        assertEquals(60L * 60_000L, MediaLimits.MAX_AUDIO_DURATION_MS)
        assertEquals(55L * 60_000L, MediaLimits.AUDIO_WARNING_DURATION_MS)
        assertEquals(5L * 60_000L, MediaLimits.AUDIO_SEGMENT_DURATION_MS)
        assertEquals(25L * 1024L * 1024L, MediaLimits.MAX_AUDIO_BYTES)
        assertEquals(1, MediaLimits.AUDIO_CHANNELS)
        assertEquals(16_000, MediaLimits.AUDIO_SAMPLE_RATE_HZ)
        assertEquals(32_000, MediaLimits.AUDIO_BITRATE_BPS)
        assertEquals(15L * 1024L * 1024L, MediaLimits.ESTIMATED_AUDIO_BYTES_PER_HOUR)
        assertEquals(100L * 1024L * 1024L, MediaLimits.MIN_FREE_SPACE_BYTES)
        assertEquals(50L * 1024L * 1024L, MediaLimits.MIN_FREE_SPACE_DURING_RECORDING_BYTES)
        assertEquals(6, MediaLimits.MAX_ATTACHMENTS_PER_ENTRY)
        assertEquals(2L * 1024L * 1024L, MediaLimits.MAX_PHOTO_BYTES)
    }

    @Test
    fun attachmentRepository_enforcesBoundaryDurationAndSizeLimits() = runBlocking {
        val device = newDevice()

        // 59:59 accepted
        val f5959 = writePatternFile(File(tempFolder.root, "a5959.m4a"), 1024)
        val a1 = device.attachmentRepo.addVoiceNoteFromTempFile(null, f5959, 59L * 60_000L + 59_000L)
        assertEquals(3_599_000L, a1.durationMs)

        // 60:00 accepted
        val f6000 = writePatternFile(File(tempFolder.root, "a6000.m4a"), 1024)
        val a2 = device.attachmentRepo.addVoiceNoteFromTempFile(null, f6000, 60L * 60_000L)
        assertEquals(3_600_000L, a2.durationMs)

        // 60:01 rejected
        val f6001 = writePatternFile(File(tempFolder.root, "a6001.m4a"), 1024)
        try {
            device.attachmentRepo.addVoiceNoteFromTempFile(null, f6001, 60L * 60_000L + 1_000L)
            fail("Expected AudioTooLong for 60:01")
        } catch (_: MediaException.AudioTooLong) {
            assertFalse("Temp file must be deleted after rejection", f6001.exists())
        }

        // Exact 25 MB accepted
        val exact25Mb = writePatternFile(File(tempFolder.root, "exact25.m4a"), MediaLimits.MAX_AUDIO_BYTES.toInt())
        val a3 = device.attachmentRepo.addVoiceNoteFromTempFile(null, exact25Mb, 60L * 60_000L)
        assertEquals(MediaLimits.MAX_AUDIO_BYTES, a3.byteSize)

        // 25 MB + 1 byte rejected
        val over25Mb = writePatternFile(File(tempFolder.root, "over25.m4a"), MediaLimits.MAX_AUDIO_BYTES.toInt() + 1)
        try {
            device.attachmentRepo.addVoiceNoteFromTempFile(null, over25Mb, 60L * 60_000L)
            fail("Expected TooLarge for 25 MB + 1")
        } catch (_: MediaException.TooLarge) {
            assertFalse("Temp file must be deleted after rejection", over25Mb.exists())
        }

        // Storage stats include voice note count and bytes.
        val stats = device.attachmentRepo.observeStorageStats().first()
        assertEquals(3, stats.audioCount)
        assertEquals(1024L + 1024L + MediaLimits.MAX_AUDIO_BYTES, stats.audioBytes)
    }

    @Test
    fun backupAndRestore_acceptsLongAndLegacyVoiceNotesMemoryBounded() = runBlocking {
        val source = newDevice()
        val largeBytes = 16 * 1024 * 1024 // ~1 hour at 32 kbps estimate
        val largeFile = writePatternFile(File(tempFolder.root, "long_note.m4a"), largeBytes)
        val longAtt = source.attachmentRepo.addVoiceNoteFromTempFile(null, largeFile, 3_600_000L)

        // Also include a small legacy-sized voice note (30 seconds, 12 KB)
        val legacyFile = writePatternFile(File(tempFolder.root, "legacy_note.m4a"), 12 * 1024)
        val legacyAtt = source.attachmentRepo.addVoiceNoteFromTempFile(null, legacyFile, 30_000L)

        source.journalRepo.createEntry(
            title = "Voice reflections",
            body = "Testing long and short voice notes.",
            mood = Mood.STEADY,
            entryDate = CalendarDate(2026, 12, 21),
            tags = listOf("Voice"),
        )

        val backupFile = File(tempFolder.root, "phase12_voice.journalbackup")
        val passphrase = "offline-voice-notes-passphrase"
        val exportResult = source.manager.exportToFile(backupFile, passphrase.toCharArray())
        assertEquals(1, exportResult.entryCount)
        assertEquals(2, exportResult.attachmentCount)
        assertTrue(backupFile.length() >= largeBytes.toLong())

        val target = newDevice()
        val parsed = target.manager.inspectFile(backupFile, passphrase.toCharArray())
        assertEquals(2, parsed.preview.attachmentCount)
        target.manager.applyRestore(parsed, RestoreMode.REPLACE)

        val restoredAttachments = target.database.attachmentDao().getAllOnce().sortedBy { it.byteSize }
        assertEquals(2, restoredAttachments.size)

        val restoredLegacy = restoredAttachments[0]
        assertEquals(legacyAtt.byteSize, restoredLegacy.byteSize)
        assertEquals(legacyAtt.durationMs, restoredLegacy.durationMs)
        assertEquals(legacyAtt.sha256, restoredLegacy.sha256)

        val restoredLong = restoredAttachments[1]
        assertEquals(longAtt.byteSize, restoredLong.byteSize)
        assertEquals(longAtt.durationMs, restoredLong.durationMs)
        assertEquals(longAtt.sha256, restoredLong.sha256)

        // Verify decrypted bytes match deterministic pattern without buffering entire file twice.
        val sampleBuf = ByteArray(1024)
        target.mediaStore.openMediaReader(restoredLong.uuid).use { reader ->
            val midOffset = 8L * 1024L * 1024L + 123L
            val read = reader.readAt(midOffset, sampleBuf, 0, sampleBuf.size)
            assertEquals(sampleBuf.size, read)
            for (i in sampleBuf.indices) {
                val expected = (((midOffset + i) * 31L + 7L) and 0xFFL).toByte()
                assertEquals("Byte mismatch at ${midOffset + i}", expected, sampleBuf[i])
            }
        }
    }

    @Test
    fun encryptedMediaReader_boundedLruCacheSupportsRandomSeeks() {
        val device = newDevice()
        val total = 12 * 65_536 + 500 // 13 chunks (> 8-chunk LRU cache)
        val src = writePatternFile(File(tempFolder.root, "lru_test.m4a"), total)
        val uuid = UUID.randomUUID().toString()
        src.inputStream().use { input -> device.mediaStore.writeMediaFromStream(uuid, input, total.toLong()) }

        val buf = ByteArray(2048)
        val expected = ByteArray(2048)
        val offsets = listOf(
            0L,
            11L * 65_536L,
            3L * 65_536L - 512L,
            0L,
            9L * 65_536L + 100L,
            total.toLong() - 2048L,
            6L * 65_536L - 1024L,
            1L * 65_536L + 50L,
            10L * 65_536L,
            0L,
        )
        device.mediaStore.openMediaReader(uuid).use { reader ->
            for (offset in offsets) {
                val count = reader.readAt(offset, buf, 0, buf.size)
                assertEquals(buf.size, count)
                for (i in expected.indices) {
                    expected[i] = (((offset + i) * 31L + 7L) and 0xFFL).toByte()
                }
                assertArrayEquals("Mismatch at offset $offset", expected, buf)
            }
        }
    }

    @Test
    fun segmentJoining_joinsMultipleSegmentsAndKeepsSegmentsOnFailure() {
        val device = newDevice()
        val store = device.mediaStore.audioSegmentStore
        val clock = AtomicLong(1_000L)
        val fakeBackend = RollingFakeBackend()

        // Successful join
        val joinCalls = mutableListOf<List<File>>()
        val controller = VoiceNoteRecorderController(
            mediaStore = device.mediaStore,
            backendFactory = { fakeBackend },
            elapsedRealtimeProvider = clock::get,
            segmentStore = store,
            segmentJoiner = object : SegmentJoiner {
                override fun joinSegments(segments: List<File>, outputFile: File): Long {
                    joinCalls.add(segments.toList())
                    outputFile.outputStream().use { out ->
                        segments.forEach { seg -> out.write(seg.readBytes()) }
                    }
                    return 600_000L
                }
            },
        )
        assertTrue(controller.start(targetEntryId = null, targetDraftKey = Draft.NEW_ENTRY_KEY))
        clock.addAndGet(300_000L)
        fakeBackend.triggerRoll()
        clock.addAndGet(300_000L)
        controller.stopAndSave()

        val completed = controller.state.value as RecordingState.Completed
        assertEquals(600_000L, completed.durationMs)
        assertTrue(completed.file.isFile)
        assertEquals(1, joinCalls.size)
        assertEquals(2, joinCalls[0].size)

        // Failing join must keep segment files intact for retry.
        val failController = VoiceNoteRecorderController(
            mediaStore = device.mediaStore,
            backendFactory = { RollingFakeBackend() },
            elapsedRealtimeProvider = clock::get,
            segmentStore = store,
            segmentJoiner = object : SegmentJoiner {
                override fun joinSegments(segments: List<File>, outputFile: File): Long {
                    throw IllegalStateException("muxer failure")
                }
            },
        )
        assertTrue(failController.start())
        clock.addAndGet(10_000L)
        failController.stopAndSave()

        val joinFailed = failController.state.value as RecordingState.JoinFailed
        val savedState = store.readState(joinFailed.sessionId)
        assertNotNull(savedState)
        assertEquals(RecordingSessionStatus.NEEDS_JOIN, savedState!!.parsedStatus)
        assertTrue(store.listValidSegments(savedState).isNotEmpty())
    }

    @Test
    fun recoveryAfterSimulatedKill_attachesToDraftAndDiscardCleansTempFiles() = runBlocking {
        val device = newDevice()
        val store = device.mediaStore.audioSegmentStore

        // Simulate a killed recording session with two segments and persisted state.json
        val session = store.createSession(
            targetEntryId = null,
            targetDraftKey = Draft.NEW_ENTRY_KEY,
            isVaultNew = false,
            startedAtUtcMs = 1_750_000_000_000L,
        )
        store.segmentFile(session.sessionId, session.segmentFileNames[0]).writeBytes(ByteArray(2048) { 0x33 })
        val (session2, seg2) = store.createNextSegmentFile(session)
        seg2.writeBytes(ByteArray(1024) { 0x44 })
        store.writeState(session2.copy(accumulatedActiveMs = 45_000L))

        val found = store.findRecoverableSession(activeSessionId = null)
        assertNotNull(found)
        assertEquals(session.sessionId, found!!.sessionId)

        // Recover attaches to draft and removes all temp session files.
        val recovered = device.attachmentRepo.recoverVoiceNoteSession(
            session = found,
            segmentStore = store,
            segmentJoiner = object : SegmentJoiner {
                override fun joinSegments(segments: List<File>, outputFile: File): Long {
                    outputFile.outputStream().use { out -> segments.forEach { out.write(it.readBytes()) } }
                    return 45_000L
                }
            },
        )
        assertEquals(3072L, recovered.byteSize)
        assertEquals(45_000L, recovered.durationMs)
        assertFalse(store.sessionDir(session.sessionId).exists())
        assertNull(store.findRecoverableSession())

        // Simulate another orphaned session and discard it cleanly.
        val discardedSession = store.createSession(null, Draft.NEW_ENTRY_KEY, false, 1_750_000_100_000L)
        store.segmentFile(discardedSession.sessionId, discardedSession.segmentFileNames[0])
            .writeBytes(ByteArray(512) { 0x55 })
        device.attachmentRepo.discardVoiceNoteSession(discardedSession.sessionId, store)
        assertFalse(store.sessionDir(discardedSession.sessionId).exists())
        assertNull(store.findRecoverableSession())
    }

    @Test
    fun freeSpaceHandling_refusesBelow100MbAndStopsGracefullyBelow50Mb() {
        var freeBytes = 80L * 1024L * 1024L
        val store = createIsolatedMediaStore { freeBytes }
        val clock = AtomicLong(1_000L)
        val controller = VoiceNoteRecorderController(
            mediaStore = store,
            backendFactory = { RollingFakeBackend() },
            elapsedRealtimeProvider = clock::get,
            freeSpaceCheckIntervalMs = 0L,
        )

        // < 100 MB refuses to start
        assertFalse(controller.start())
        val startErr = controller.state.value as RecordingState.Error
        assertTrue(startErr.isLowSpace)

        // >= 100 MB starts fine
        freeBytes = 120L * 1024L * 1024L
        assertTrue(controller.start())

        // Dropping below 50 MB during recording stops gracefully and saves
        clock.addAndGet(15_000L)
        freeBytes = 40L * 1024L * 1024L
        controller.tick()
        val completed = controller.state.value as RecordingState.Completed
        assertTrue(completed.lowSpaceStopped)
        assertTrue(completed.file.isFile)
        assertEquals(15_000L, completed.durationMs)
    }

    @Test
    fun interruptionHandling_pausesAndKeepsAudioOnFocusLossAndCallMode() {
        val store = createIsolatedMediaStore()
        val clock = AtomicLong(1_000L)
        var lostFocusCallback: (() -> Unit)? = null
        val controller = VoiceNoteRecorderController(
            mediaStore = store,
            backendFactory = { RollingFakeBackend() },
            elapsedRealtimeProvider = clock::get,
            requestAudioFocus = { cb ->
                lostFocusCallback = cb
                true
            },
        )
        assertTrue(controller.start())
        clock.addAndGet(20_000L)
        controller.tick()

        lostFocusCallback!!.invoke()
        val paused = controller.state.value as RecordingState.Active
        assertTrue(paused.isPaused)
        assertTrue(paused.pausedByInterruption)
        assertEquals(20_000L, paused.elapsedMs)

        // Verify call audio mode helper without READ_PHONE_STATE permission.
        assertTrue(VoiceRecordingService.isCallAudioMode(AudioManager.MODE_RINGTONE))
        assertTrue(VoiceRecordingService.isCallAudioMode(AudioManager.MODE_IN_CALL))
        assertTrue(VoiceRecordingService.isCallAudioMode(AudioManager.MODE_IN_COMMUNICATION))
        assertFalse(VoiceRecordingService.isCallAudioMode(AudioManager.MODE_NORMAL))
    }

    @Test
    fun ongoingNotification_isSecretLowPriorityAndContainsNoJournalData() {
        ReminderNotifications.ensureChannels(baseContext)
        val notif = ReminderNotifications.buildRecordingNotification(
            context = baseContext,
            isPaused = false,
            pauseResumeIntent = null,
            stopIntent = null,
            showPortrait = false,
            isLiteMode = true,
        )
        val title = notif.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = notif.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertEquals("VELORA is recording a voice note", title)
        assertFalse("Notification must not contain digits or counts: $body", body.any { it.isDigit() })
        assertEquals(NotificationCompat.VISIBILITY_SECRET, notif.visibility)
        assertTrue((notif.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertEquals(NotificationCompat.CATEGORY_SERVICE, notif.category)
    }

    @Test
    fun durationFormatting_andPlayerSeekSkipSpeedAndMutualExclusion() {
        assertEquals("0:00:00", formatMediaDuration(0L))
        assertEquals("0:01:05", formatMediaDuration(65_000L))
        assertEquals("0:59:59", formatMediaDuration(3_599_000L))
        assertEquals("1:00:00", formatMediaDuration(3_600_000L))
        assertEquals("1:00:00", MarkdownExporter.formatVoiceNoteDuration(3_600_000L))
        assertEquals("0:02:03", MarkdownExporter.formatVoiceNoteDuration(123_000L))

        assertEquals(0L, VoiceNotePlayer.clampSeekPosition(-5_000L, 60_000L))
        assertEquals(60_000L, VoiceNotePlayer.clampSeekPosition(90_000L, 60_000L))
        assertEquals(45_000L, VoiceNotePlayer.computeSkipTarget(30_000L, 15_000L, 60_000L))
        assertEquals(0L, VoiceNotePlayer.computeSkipTarget(5_000L, -15_000L, 60_000L))
        assertEquals(60_000L, VoiceNotePlayer.computeSkipTarget(55_000L, 15_000L, 60_000L))

        assertEquals(1.25f, VoiceNotePlayer.nextPlaybackSpeed(1f))
        assertEquals(1.5f, VoiceNotePlayer.nextPlaybackSpeed(1.25f))
        assertEquals(2f, VoiceNotePlayer.nextPlaybackSpeed(1.5f))
        assertEquals(0.75f, VoiceNotePlayer.nextPlaybackSpeed(2f))
        assertEquals(1f, VoiceNotePlayer.nextPlaybackSpeed(0.75f))
        assertEquals("0.75x", VoiceNotePlayer.formatSpeedLabel(0.75f))
        assertEquals("1x", VoiceNotePlayer.formatSpeedLabel(1f))
        assertEquals("1.25x", VoiceNotePlayer.formatSpeedLabel(1.25f))
        assertEquals("1.5x", VoiceNotePlayer.formatSpeedLabel(1.5f))
        assertEquals("2x", VoiceNotePlayer.formatSpeedLabel(2f))

        // Mutual exclusion: starting recording stops playback callback.
        var playbackStopped = false
        val store = createIsolatedMediaStore()
        val controller = VoiceNoteRecorderController(
            mediaStore = store,
            backendFactory = { RollingFakeBackend() },
            onStopPlayback = { playbackStopped = true },
        )
        assertTrue(controller.start())
        assertTrue(playbackStopped)
        controller.cancelAndDiscard()

        // Privacy proof maps foreground service permissions properly.
        val report = PrivacyProofInspector.inspect(baseContext, allowScreenshots = false)
        assertFalse(report.hasInternetPermission)
        assertFalse(report.hasNetworkStatePermission)
    }

    private fun createIsolatedMediaStore(
        freeSpaceProvider: () -> Long = { 2L * 1024L * 1024L * 1024L },
    ): MediaStore {
        val noBackup = tempFolder.newFolder("nb_${System.nanoTime()}")
        val cache = tempFolder.newFolder("c_${System.nanoTime()}")
        val wrapped = object : ContextWrapper(baseContext) {
            override fun getNoBackupFilesDir(): File = noBackup
            override fun getCacheDir(): File = cache
            override fun getApplicationContext(): Context = this
        }
        val keyManager = MediaKeyManager(
            context = wrapped,
            wrapKey = { plain, _ -> plain.copyOf() },
            unwrapKey = { payload, _ -> payload.copyOf() },
        )
        return MediaStore(
            context = wrapped,
            keyManager = keyManager,
            freeSpaceProvider = freeSpaceProvider,
        )
    }

    private fun writePatternFile(target: File, size: Int): File {
        FileOutputStream(target).use { out ->
            val buf = ByteArray(minOf(65_536, maxOf(1, size)))
            var written = 0
            while (written < size) {
                val n = minOf(buf.size, size - written)
                for (i in 0 until n) {
                    buf[i] = (((written + i).toLong() * 31L + 7L) and 0xFFL).toByte()
                }
                out.write(buf, 0, n)
                written += n
            }
        }
        return target
    }

    private class RollingFakeBackend : RecorderBackend {
        private var outputFile: File? = null
        private var queuedNextFile: File? = null
        private var onNextStarted: (() -> Unit)? = null

        override fun start(outputFile: File) {
            this.outputFile = outputFile
            outputFile.writeBytes(ByteArray(1024) { 0x11 })
        }

        override fun setNextOutputFile(nextFile: File): Boolean {
            queuedNextFile = nextFile
            nextFile.writeBytes(ByteArray(0))
            return true
        }

        override fun setOnNextOutputFileStarted(listener: () -> Unit) {
            onNextStarted = listener
        }

        fun triggerRoll() {
            val next = queuedNextFile ?: return
            outputFile = next
            queuedNextFile = null
            next.writeBytes(ByteArray(1024) { 0x22 })
            onNextStarted?.invoke()
        }

        override fun pause() = Unit
        override fun resume() = Unit
        override fun stop() = Unit
        override fun release() = Unit
        override fun maxAmplitude(): Int = 10_000
    }

    private fun wrapAes(secret: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(secret, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        val ct = cipher.doFinal(plaintext)
        return ByteBuffer.allocate(iv.size + ct.size).put(iv).put(ct).array()
    }

    private fun unwrapAes(secret: ByteArray, payload: ByteArray, aad: ByteArray): ByteArray {
        val iv = payload.copyOfRange(0, 12)
        val ct = payload.copyOfRange(12, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(secret, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(ct)
    }
}
