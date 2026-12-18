package com.ayomidade.journal.android.backup

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Mood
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
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class BackupMediaV2Test {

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

    private fun newDevice(clock: () -> Long = { 1_750_000_000_000L }): Device {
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
            chunkSize = 4096,
            freeSpaceProvider = { 4L * 1024L * 1024L * 1024L },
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
            todayProvider = { CalendarDate(2026, 12, 17) },
        )
        return Device(db, journalRepo, attachmentRepo, mediaStore, settings, manager)
    }

    @Test
    fun v2RoundTrip_restoresByteIdenticalPhotosAndAudioAndMatchesManifest() = runBlocking {
        var now = 1_700_000_000_000L
        val source = newDevice { now.also { now += 1_000L } }

        val photoAtt = source.attachmentRepo.addPhotoFromStream(null) {
            ByteArrayInputStream(makeJpeg(160, 120, Color.rgb(30, 80, 130)))
        }
        val audioBytes = ByteArray(18_500).also(random::nextBytes)
        val audioAtt = addAudio(source, audioBytes, durationMs = 24_000L)
        source.journalRepo.createEntry(
            title = "Beach walk",
            body = "Heard the waves clearly.",
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 12, 17),
            tags = listOf("Ocean"),
        )

        val expectedPhotoBytes = source.mediaStore.openMediaReader(photoAtt.uuid).use { it.readAllBytes() }
        val backupFile = File(tempFolder.root, "v2_roundtrip.journalbackup")
        val passphrase = "correct-horse-battery-staple"
        val exportResult = source.manager.exportToFile(backupFile, passphrase.toCharArray())
        assertEquals(1, exportResult.entryCount)
        assertEquals(2, exportResult.attachmentCount)

        // Header reports format version 4.
        val header = FileInputStream(backupFile).use { fastCrypto.readHeader(it) }
        assertEquals(4, header.formatVersion)

        // Restore onto a brand-new device with a different Keystore-wrapped media key.
        val target = newDevice { 1_800_000_000_000L }
        val parsed = target.manager.inspectFile(backupFile, passphrase.toCharArray())
        assertEquals(4, parsed.manifest.formatVersion)
        assertEquals(2, parsed.preview.attachmentCount)
        assertEquals(expectedPhotoBytes.size.toLong() + audioBytes.size.toLong(), parsed.preview.totalAttachmentBytes)

        val restoreResult = target.manager.applyRestore(parsed, RestoreMode.REPLACE)
        assertEquals(2, restoreResult.restoredAttachments)

        val restoredEntries = target.journalRepo.observeEntries().first()
        assertEquals(1, restoredEntries.size)
        val restoredAtts = target.attachmentRepo.observeActiveForEntry(restoredEntries.first().id).first()
        assertEquals(setOf(photoAtt.uuid, audioAtt.uuid), restoredAtts.map { it.uuid }.toSet())

        val actualPhotoBytes = target.mediaStore.openMediaReader(photoAtt.uuid).use { it.readAllBytes() }
        val actualAudioBytes = target.mediaStore.openMediaReader(audioAtt.uuid).use { it.readAllBytes() }
        assertArrayEquals(expectedPhotoBytes, actualPhotoBytes)
        assertArrayEquals(audioBytes, actualAudioBytes)
        assertTrue(target.mediaStore.stagingDir.listFiles().isNullOrEmpty())
    }

    @Test
    fun tamperedMediaByte_failsInspectAndLeavesTargetUntouched() = runBlocking {
        val source = newDevice()
        val largeAudio = ByteArray(160_000).also(random::nextBytes)
        addAudio(source, largeAudio, durationMs = 40_000L)
        source.journalRepo.createEntry("Big note", "Body", Mood.GOOD, CalendarDate(2026, 12, 17), emptyList())

        val backupFile = File(tempFolder.root, "tampered.journalbackup")
        val pass = "strong-test-passphrase-123"
        source.manager.exportToFile(backupFile, pass.toCharArray())

        // Flip a byte near the end (later encrypted chunk containing media).
        val bytes = backupFile.readBytes()
        bytes[bytes.size - 25] = (bytes[bytes.size - 25].toInt() xor 0xFF).toByte()
        backupFile.writeBytes(bytes)

        val target = newDevice()
        val existingBytes = ByteArray(1024) { 0x5A }
        val existingAtt = addAudio(target, existingBytes, durationMs = 3_000L)
        target.journalRepo.createEntry("Keep me", "Untouched", Mood.STEADY, CalendarDate(2026, 12, 1), emptyList())

        try {
            target.manager.inspectFile(backupFile, pass.toCharArray())
            fail("Expected tampered backup to fail inspection")
        } catch (e: BackupException) {
            assertTrue("Expected CorruptFile, got $e", e is BackupException.CorruptFile)
        }

        assertTrue(target.mediaStore.stagingDir.listFiles().isNullOrEmpty())
        assertEquals(1, target.journalRepo.observeEntries().first().size)
        assertArrayEquals(
            existingBytes,
            target.mediaStore.openMediaReader(existingAtt.uuid).use { it.readAllBytes() },
        )
    }

    @Test
    fun craftedV1Backup_withoutAttachmentsField_restoresCleanly() = runBlocking {
        val entryUuid = UUID.randomUUID().toString()
        val manifestJson = """
            {"formatVersion":1,"appVersion":"1.0.0","schemaVersion":2,"createdAt":1700000000000,"entryCount":1,"tagCount":0,"attachmentCount":0}
        """.trimIndent()
        val dataJson = """
            {"entries":[{"uuid":"$entryUuid","title":"From v1","body":"Old backup body","mood":4,"entryDate":"2025-05-01","createdAt":1700000000000,"updatedAt":1700000000000}],"tags":[],"entryTags":[]}
        """.trimIndent()

        val v1File = File(tempFolder.root, "legacy_v1.journalbackup")
        val pass = "legacy-passphrase-999"
        FileOutputStream(v1File).use { raw ->
            fastCrypto.openEncryptingStream(raw, pass.toCharArray(), formatVersion = 1).use { gcm ->
                ZipOutputStream(gcm).use { zos ->
                    zos.putNextEntry(ZipEntry("manifest.json"))
                    zos.write(manifestJson.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    zos.putNextEntry(ZipEntry("data.json"))
                    zos.write(dataJson.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    zos.putNextEntry(ZipEntry("attachments/"))
                    zos.closeEntry()
                }
            }
        }

        val target = newDevice()
        val parsed = target.manager.inspectFile(v1File, pass.toCharArray())
        assertEquals(1, parsed.manifest.formatVersion)
        assertEquals(0, parsed.preview.attachmentCount)
        assertEquals(0L, parsed.preview.totalAttachmentBytes)

        target.manager.applyRestore(parsed, RestoreMode.MERGE)
        val entries = target.journalRepo.observeEntries().first()
        assertEquals(1, entries.size)
        assertEquals("From v1", entries.first().title)
        assertEquals(entryUuid, entries.first().uuid)
    }

    @Test
    fun restoreRollback_stagingMoveAndCommitFailuresLeaveTargetUntouched() = runBlocking {
        val source = newDevice()
        addAudio(source, ByteArray(4096) { 0x11 }, durationMs = 2_000L)
        addAudio(source, ByteArray(4096) { 0x22 }, durationMs = 2_000L)
        source.journalRepo.createEntry("New entry", "New body", Mood.BRIGHT, CalendarDate(2026, 12, 17), emptyList())

        val backupFile = File(tempFolder.root, "rollback.journalbackup")
        val pass = "rollback-passphrase-123"
        source.manager.exportToFile(backupFile, pass.toCharArray())

        val target = newDevice()
        val existingBytes = ByteArray(2048) { 0x77 }
        val existingAtt = addAudio(target, existingBytes, durationMs = 4_000L)
        target.journalRepo.createEntry("Original", "Original body", Mood.GOOD, CalendarDate(2026, 12, 10), emptyList())

        // 1. Failure halfway through staging media clears staging and leaves target intact.
        var stagedCount = 0
        try {
            target.manager.inspectFile(
                file = backupFile,
                passphrase = pass.toCharArray(),
                onBeforeStageAttachmentForTest = {
                    stagedCount++
                    if (stagedCount == 2) throw RuntimeException("Simulated staging crash")
                },
            )
            fail("Expected staging failure")
        } catch (_: Throwable) {
            // Expected.
        }
        assertTrue(target.mediaStore.stagingDir.listFiles().isNullOrEmpty())
        assertTargetIntact(target, existingAtt.uuid, existingBytes)

        // 2. Re-inspect cleanly, then fail before moving media.
        val parsed = target.manager.inspectFile(backupFile, pass.toCharArray())
        try {
            target.manager.applyRestore(
                parsed = parsed,
                mode = RestoreMode.REPLACE,
                onBeforeMoveMediaForTest = { throw RuntimeException("Simulated move crash") },
            )
            fail("Expected move failure")
        } catch (_: RuntimeException) {
            // Expected.
        }
        assertTargetIntact(target, existingAtt.uuid, existingBytes)
        assertFalse(target.manager.hasSafetySnapshot())

        // 3. Re-inspect cleanly, then fail inside DB transaction before commit (after media swap).
        val parsed2 = target.manager.inspectFile(backupFile, pass.toCharArray())
        try {
            target.manager.applyRestore(
                parsed = parsed2,
                mode = RestoreMode.REPLACE,
                onBeforeCommitForTest = { throw RuntimeException("Simulated DB commit crash") },
            )
            fail("Expected commit failure")
        } catch (_: RuntimeException) {
            // Expected.
        }
        assertTargetIntact(target, existingAtt.uuid, existingBytes)
        assertFalse(target.manager.hasSafetySnapshot())
    }

    @Test
    fun replaceFollowedByUndo_restoresOldDbAndMediaByteIdentically() = runBlocking {
        val source = newDevice()
        val bytesB = ByteArray(5000).also(random::nextBytes)
        val attB = addAudio(source, bytesB, durationMs = 6_000L)
        source.journalRepo.createEntry("Entry B", "Body B", Mood.LOW, CalendarDate(2026, 12, 17), emptyList())
        val backupFile = File(tempFolder.root, "replace_undo.journalbackup")
        val pass = "undo-passphrase-1234"
        source.manager.exportToFile(backupFile, pass.toCharArray())

        val target = newDevice()
        val bytesA = ByteArray(6000).also(random::nextBytes)
        val attA = addAudio(target, bytesA, durationMs = 7_000L)
        target.journalRepo.createEntry("Entry A", "Body A", Mood.BRIGHT, CalendarDate(2026, 12, 1), emptyList())

        val parsed = target.manager.inspectFile(backupFile, pass.toCharArray())
        target.manager.applyRestore(parsed, RestoreMode.REPLACE)

        assertTrue(target.manager.hasSafetySnapshot())
        assertEquals(listOf("Entry B"), target.journalRepo.observeEntries().first().map { it.title })
        assertArrayEquals(bytesB, target.mediaStore.openMediaReader(attB.uuid).use { it.readAllBytes() })
        assertFalse(target.mediaStore.mediaFileExists(attA.uuid))

        // Undo brings back Entry A and its encrypted media file byte-identically.
        val undone = target.manager.undoLastRestore()
        assertEquals(1, undone?.totalEntries)
        assertFalse(target.manager.hasSafetySnapshot())
        assertEquals(listOf("Entry A"), target.journalRepo.observeEntries().first().map { it.title })
        assertArrayEquals(bytesA, target.mediaStore.openMediaReader(attA.uuid).use { it.readAllBytes() })
        assertFalse(target.mediaStore.mediaFileExists(attB.uuid))
    }

    @Test
    fun mergeAndDeleteSafetySnapshot_behaveCleanly() = runBlocking {
        val source = newDevice()
        val bytesX = ByteArray(3000).also(random::nextBytes)
        val attX = addAudio(source, bytesX, durationMs = 5_000L)
        source.journalRepo.createEntry("Shared", "Body", Mood.GOOD, CalendarDate(2026, 12, 15), emptyList())
        val backupFile = File(tempFolder.root, "merge.journalbackup")
        val pass = "merge-passphrase-1234"
        source.manager.exportToFile(backupFile, pass.toCharArray())

        val target = newDevice()
        val parsed1 = target.manager.inspectFile(backupFile, pass.toCharArray())
        target.manager.applyRestore(parsed1, RestoreMode.MERGE)
        val parsed2 = target.manager.inspectFile(backupFile, pass.toCharArray())
        target.manager.applyRestore(parsed2, RestoreMode.MERGE)

        assertEquals(1, target.database.attachmentDao().getAllOnce().size)
        assertArrayEquals(bytesX, target.mediaStore.openMediaReader(attX.uuid).use { it.readAllBytes() })

        // Replace creates a safety snapshot; deleteSafetySnapshot removes it and its media directory.
        val parsed3 = target.manager.inspectFile(backupFile, pass.toCharArray())
        target.manager.applyRestore(parsed3, RestoreMode.REPLACE)
        assertTrue(target.manager.hasSafetySnapshot())
        target.manager.deleteSafetySnapshot()
        assertFalse(target.manager.hasSafetySnapshot())
        assertFalse(target.mediaStore.snapshotMediaDir.exists())
    }

    private suspend fun assertTargetIntact(target: Device, expectedUuid: String, expectedBytes: ByteArray) {
        val entries = target.journalRepo.observeEntries().first()
        assertEquals(listOf("Original"), entries.map { it.title })
        val atts = target.attachmentRepo.observeActiveForEntry(entries.first().id).first()
        assertEquals(listOf(expectedUuid), atts.map { it.uuid })
        assertArrayEquals(expectedBytes, target.mediaStore.openMediaReader(expectedUuid).use { it.readAllBytes() })
    }

    private suspend fun addAudio(device: Device, bytes: ByteArray, durationMs: Long) =
        device.mediaStore.createAudioTempFile().let { tmp ->
            tmp.writeBytes(bytes)
            device.attachmentRepo.addVoiceNoteFromTempFile(null, tmp, durationMs)
        }

    private fun makeJpeg(width: Int, height: Int, color: Int): ByteArray =
        ByteArrayOutputStream().use { out ->
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(color)
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            bmp.recycle()
            out.toByteArray()
        }

    private fun wrapAes(key: ByteArray, plain: ByteArray, aad: ByteArray): ByteArray {
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        val ct = cipher.doFinal(plain)
        return ByteBuffer.allocate(4 + iv.size + ct.size).putInt(iv.size).put(iv).put(ct).array()
    }

    private fun unwrapAes(key: ByteArray, payload: ByteArray, aad: ByteArray): ByteArray {
        val buf = ByteBuffer.wrap(payload)
        val ivLen = buf.int
        val iv = ByteArray(ivLen).also(buf::get)
        val ct = ByteArray(buf.remaining()).also(buf::get)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(ct)
    }
}
