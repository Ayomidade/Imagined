package com.ayomidade.journal.android.letters

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.backup.BackupCrypto
import com.ayomidade.journal.android.backup.BackupException
import com.ayomidade.journal.android.backup.BackupManager
import com.ayomidade.journal.android.backup.RestoreMode
import com.ayomidade.journal.android.backup.SafetySnapshotStore
import com.ayomidade.journal.android.backup.SnapshotKeyUnwrapper
import com.ayomidade.journal.android.backup.SnapshotKeyWrapper
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.export.ExportException
import com.ayomidade.journal.android.export.ExportFormat
import com.ayomidade.journal.android.export.ExportManager
import com.ayomidade.journal.android.export.ExportRequest
import com.ayomidade.journal.android.export.ExportScope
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
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class LetterBackupAndExportTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var baseContext: Context
    private val scopes = mutableListOf<CoroutineScope>()
    private val databases = mutableListOf<JournalDatabase>()
    private val fastCrypto = BackupCrypto(defaultIterations = 200, minIterations = 200, defaultChunkSize = 65_536)

    private class Device(
        val db: JournalDatabase,
        val repo: JournalRepository,
        val settings: SettingsRepository,
        val backup: BackupManager,
        val export: ExportManager,
        val afterRestoreCalls: AtomicInteger,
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

    private fun newDevice(clock: () -> Long = { 1_765_000_000_000L }): Device {
        val id = UUID.randomUUID().toString()
        val noBackup = tempFolder.newFolder("nb_$id")
        val cache = tempFolder.newFolder("cache_$id")
        val ctx = object : ContextWrapper(baseContext) {
            override fun getNoBackupFilesDir(): File = noBackup
            override fun getCacheDir(): File = cache
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        scopes.add(scope)
        val ds = PreferenceDataStoreFactory.create(scope = scope) { File(noBackup, "prefs.preferences_pb") }
        val settings = SettingsRepository(ds)
        val db = Room.inMemoryDatabaseBuilder(ctx, JournalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        databases.add(db)
        val wrapSecret = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val keyManager = MediaKeyManager(
            context = ctx,
            wrapKey = { plaintext, aad ->
                val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(wrapSecret, "AES"), GCMParameterSpec(128, iv))
                c.updateAAD(aad)
                val ct = c.doFinal(plaintext)
                ByteBuffer.allocate(4 + iv.size + ct.size).putInt(iv.size).put(iv).put(ct).array()
            },
            unwrapKey = { blob, aad ->
                val buf = ByteBuffer.wrap(blob)
                val iv = ByteArray(buf.int).also { buf.get(it) }
                val ct = ByteArray(buf.remaining()).also { buf.get(it) }
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, SecretKeySpec(wrapSecret, "AES"), GCMParameterSpec(128, iv))
                c.updateAAD(aad)
                c.doFinal(ct)
            },
        )
        val mediaStore = MediaStore(
            context = ctx,
            keyManager = keyManager,
            freeSpaceProvider = { 4L * 1024L * 1024L * 1024L },
        )
        val bitmapCache = MediaBitmapCache(mediaStore)
        val attachmentRepo = AttachmentRepository(ctx, db, mediaStore, bitmapCache, Dispatchers.Unconfined, clock)
        val repo = JournalRepository(db, clockMillis = clock, ioDispatcher = Dispatchers.Unconfined)
        val afterRestore = AtomicInteger(0)
        val snapshotStore = SafetySnapshotStore(
            snapshotFile = File(noBackup, "safety_snapshot.bin"),
            wrapKey = SnapshotKeyWrapper { plaintext, aad ->
                val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(wrapSecret, "AES"), GCMParameterSpec(128, iv))
                c.updateAAD(aad)
                val ct = c.doFinal(plaintext)
                ByteBuffer.allocate(4 + iv.size + ct.size).putInt(iv.size).put(iv).put(ct).array()
            },
            unwrapKey = SnapshotKeyUnwrapper { blob, aad ->
                val buf = ByteBuffer.wrap(blob)
                val iv = ByteArray(buf.int).also { buf.get(it) }
                val ct = ByteArray(buf.remaining()).also { buf.get(it) }
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, SecretKeySpec(wrapSecret, "AES"), GCMParameterSpec(128, iv))
                c.updateAAD(aad)
                c.doFinal(ct)
            },
        )
        val backup = BackupManager(
            context = ctx,
            database = db,
            settingsRepository = settings,
            crypto = fastCrypto,
            safetySnapshotStore = snapshotStore,
            mediaStore = mediaStore,
            attachmentRepository = attachmentRepo,
            mediaBitmapCache = bitmapCache,
            ioDispatcher = Dispatchers.Unconfined,
            clockMillis = clock,
            onAfterRestore = { afterRestore.incrementAndGet() },
        )
        val export = ExportManager(
            context = ctx,
            database = db,
            mediaStore = mediaStore,
            isVaultUnlocked = { false },
            ioDispatcher = Dispatchers.Unconfined,
            freeSpaceProvider = { 500_000_000L },
        )
        return Device(db, repo, settings, backup, export, afterRestore)
    }

    @Test
    fun backupV5RoundTrip_preservesSealedStateAndNotificationTime_andExcludesFromVisibleCount() = runBlocking {
        val today = CalendarDate(2026, 12, 18)
        val source = newDevice { 1_765_000_000_000L }
        source.settings.setLetterNotificationTime(7, 45)
        source.repo.createEntry("Public note", "Hello", Mood.GOOD, today, tags = emptyList())
        val sealedId = source.repo.createSealedLetter(
            title = "CapsuleTitle",
            body = "CapsuleBody",
            mood = Mood.BRIGHT,
            entryDate = today,
            sealedUntil = today.plusDays(90),
            label = "Spring capsule",
            today = today,
        )
        val sealedUuid = source.repo.getEntry(sealedId)!!.uuid

        val backupFile = File(tempFolder.root, "v5_letters.journalbackup")
        val pass = "letters-backup-pass-123"
        source.backup.exportToFile(backupFile, pass.toCharArray())

        // lastBackupEntryCount only counts visible entries (not sealed letters).
        assertEquals(1, source.settings.settings.first().lastBackupEntryCount)

        val target = newDevice { 1_765_100_000_000L }
        val parsed = target.backup.inspectFile(backupFile, pass.toCharArray())
        assertEquals(6, parsed.manifest.formatVersion)
        target.backup.applyRestore(parsed, RestoreMode.REPLACE, applyTheme = true)

        assertEquals(1, target.afterRestoreCalls.get())
        assertEquals(7, target.settings.settings.first().letterNotificationHour)
        assertEquals(45, target.settings.settings.first().letterNotificationMinute)
        assertEquals(1, target.repo.countEntries())
        val restoredLetter = target.db.entryDao().findEntryByUuid(sealedUuid)
        assertNotNull(restoredLetter)
        assertEquals("LETTER", restoredLetter!!.kind)
        assertNull(restoredLetter.openedAt)
        assertEquals("Spring capsule", restoredLetter.label)
        assertTrue(target.repo.searchEntries("CapsuleBody").isEmpty())
    }

    @Test
    fun backupMerge_openedAlwaysBeatsSealedEvenWithOlderUpdatedAt() = runBlocking {
        val today = CalendarDate(2026, 12, 18)
        // Device A opened the letter at an OLDER updatedAt timestamp.
        val deviceA = newDevice { 1_765_000_000_000L }
        val letterIdA = deviceA.repo.createSealedLetter(
            title = "MergeLetter",
            body = "Important merge text",
            mood = Mood.STEADY,
            entryDate = today,
            sealedUntil = today.plusDays(10),
            label = "Wait",
            today = today,
        )
        assertTrue(deviceA.repo.openLetter(letterIdA, Mood.GOOD, openedEarly = false, openedAtMillis = 1_765_000_001_000L))
        val uuid = deviceA.repo.getEntry(letterIdA)!!.uuid

        // Device B has the SAME letter still sealed with a NEWER updatedAt timestamp.
        val deviceB = newDevice { 1_765_500_000_000L }
        deviceB.db.entryDao().insertEntry(
            deviceA.db.entryDao().findEntryByUuid(uuid)!!.copy(
                id = 0L,
                openedAt = null,
                openedEarly = false,
                moodNow = null,
                sealedUntil = today.plusDays(40).toIsoString(),
                updatedAt = 1_765_900_000_000L,
            ),
        )

        // Export B (sealed, newer) -> merge into A (opened, older): A stays OPENED!
        val sealedBackup = File(tempFolder.root, "sealed_newer.journalbackup")
        val pass = "merge-pass-123"
        deviceB.backup.exportToFile(sealedBackup, pass.toCharArray())
        val parsedSealed = deviceA.backup.inspectFile(sealedBackup, pass.toCharArray())
        deviceA.backup.applyRestore(parsedSealed, RestoreMode.MERGE)
        val afterMergeOnA = deviceA.db.entryDao().findEntryByUuid(uuid)!!
        assertNotNull("Opened letter must not be reverted to sealed by merge", afterMergeOnA.openedAt)
        assertEquals(Mood.GOOD.value, afterMergeOnA.moodNow)

        // Export A (opened, older) -> merge into B (sealed, newer): B becomes OPENED!
        val openedBackup = File(tempFolder.root, "opened_older.journalbackup")
        deviceA.backup.exportToFile(openedBackup, pass.toCharArray())
        val parsedOpened = deviceB.backup.inspectFile(openedBackup, pass.toCharArray())
        deviceB.backup.applyRestore(parsedOpened, RestoreMode.MERGE)
        val afterMergeOnB = deviceB.db.entryDao().findEntryByUuid(uuid)!!
        assertNotNull("Opened state must win over sealed even with older updatedAt", afterMergeOnB.openedAt)
        assertEquals(1, deviceB.repo.searchEntries("Important merge text").size)
    }

    @Test
    fun exportSkipsSealedLettersAndReportsCount_andBlocksSingleSealedExport() = runBlocking {
        val today = CalendarDate(2026, 12, 18)
        val dev = newDevice()
        dev.repo.createEntry("Exportable entry", "Include me", Mood.GOOD, today, tags = emptyList())
        val sealed1 = dev.repo.createSealedLetter("HiddenOne", "Do not export 1", Mood.LOW, today, today.plusDays(10), "One", today = today)
        dev.repo.createSealedLetter("HiddenTwo", "Do not export 2", Mood.LOW, today, today.plusDays(20), "Two", today = today)

        val zipFile = File(tempFolder.root, "export_skip.zip")
        val mdOutcome = dev.export.exportToFile(
            file = zipFile,
            request = ExportRequest(scope = ExportScope.All, format = ExportFormat.MARKDOWN),
            reauthVerified = true,
        )
        assertEquals(1, mdOutcome.entryCount)
        assertEquals(2, mdOutcome.skippedSealedLetters)

        val allZipText = buildString {
            ZipInputStream(FileInputStream(zipFile)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    append(entry.name).append('\n')
                    append(zis.readBytes().toString(Charsets.UTF_8)).append('\n')
                }
            }
        }
        assertTrue(allZipText.contains("Exportable entry"))
        assertFalse(allZipText.contains("HiddenOne"))
        assertFalse(allZipText.contains("Do not export 1"))
        assertFalse(allZipText.contains("HiddenTwo"))

        try {
            dev.export.exportToFile(
                file = File(tempFolder.root, "single_sealed.zip"),
                request = ExportRequest(scope = ExportScope.SingleEntry(sealed1), format = ExportFormat.MARKDOWN),
                reauthVerified = true,
            )
            fail("Expected ExportException.SealedLetter")
        } catch (_: ExportException.SealedLetter) {
            // Expected.
        }
    }

    @Test
    fun exportOnlySealedLetters_throwsEmptySelectionWithSkippedCount() = runBlocking {
        val today = CalendarDate(2026, 12, 18)
        val dev = newDevice()
        dev.repo.createSealedLetter("OnlySealed", "Secret", Mood.STEADY, today, today.plusDays(5), null, today = today)
        try {
            dev.export.exportToFile(
                file = File(tempFolder.root, "empty_sealed.zip"),
                request = ExportRequest(scope = ExportScope.All, format = ExportFormat.MARKDOWN),
                reauthVerified = true,
            )
            fail("Expected ExportException.EmptySelection")
        } catch (e: ExportException.EmptySelection) {
            assertEquals(1, e.skippedSealedLetters)
        }
    }
}
