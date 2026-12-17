package com.ayomidade.journal.android.backup

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.EntryEntity
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.ThemeMode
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
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class BackupRestoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private val scopes = mutableListOf<CoroutineScope>()
    private val databases = mutableListOf<JournalDatabase>()
    private val testKey = ByteArray(32) { (it * 7 + 3).toByte() }
    private val fastCrypto = BackupCrypto(
        defaultIterations = 200,
        minIterations = 200,
        defaultChunkSize = 65_536,
    )

    private data class DeviceHarness(
        val database: JournalDatabase,
        val repository: JournalRepository,
        val settings: SettingsRepository,
        val snapshotStore: SafetySnapshotStore,
        val manager: BackupManager,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        databases.forEach { runCatching { it.close() } }
        scopes.forEach { it.cancel() }
        databases.clear()
        scopes.clear()
    }

    private fun newDevice(clock: () -> Long = { 1_750_000_000_000L }): DeviceHarness {
        val db = JournalDatabase.buildInMemory(context).also(databases::add)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also(scopes::add)
        val dsFile = File(tempFolder.root, "settings_${UUID.randomUUID()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { dsFile }
        val settings = SettingsRepository(dataStore)
        val snapshotFile = File(tempFolder.root, "snapshot_${UUID.randomUUID()}.bin")
        val snapshotStore = SafetySnapshotStore(
            snapshotFile = snapshotFile,
            wrapKey = SnapshotKeyWrapper { plain, aad -> wrapInMemory(plain, aad) },
            unwrapKey = SnapshotKeyUnwrapper { payload, aad -> unwrapInMemory(payload, aad) },
        )
        val repo = JournalRepository(db, clockMillis = clock)
        val manager = BackupManager(
            context = context,
            database = db,
            settingsRepository = settings,
            crypto = fastCrypto,
            safetySnapshotStore = snapshotStore,
            appVersion = "1.0-test",
            ioDispatcher = Dispatchers.Unconfined,
            clockMillis = clock,
            todayProvider = { CalendarDate(2026, 12, 17) },
        )
        return DeviceHarness(db, repo, settings, snapshotStore, manager)
    }

    @Test
    fun roundTrip_2000EntriesSpecialCharsEmojiLongBodyAndNoSecrets() = runBlocking {
        var now = 1_700_000_000_000L
        val source = newDevice { now.also { now += 1_000L } }
        source.settings.setThemeMode(ThemeMode.DARK)
        source.settings.setDynamicColor(true)
        source.settings.setBiometricEnabled(true)
        source.settings.setAllowScreenshots(true)

        val longBody = buildString(110_000) {
            repeat(2_000) { i ->
                append("Line $i: café résumé 日本語 🌿✨ \"quotes\" & \\backslash\\ 'apostrophe'.\n")
            }
        }
        source.repository.createEntry(
            title = "Special \"chars\" & emoji 🎉🌍 «safe»?",
            body = longBody,
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 12, 17),
            tags = listOf("Gratitude", "Café Notes"),
        )

        val bulkEntries = (1..1_999).map { i ->
            val day = (i % 28) + 1
            val month = ((i / 28) % 12) + 1
            EntryEntity(
                uuid = UUID.randomUUID().toString(),
                title = "Entry #$i",
                body = "Body text for entry $i with searchable token zebra$i",
                mood = (i % 5) + 1,
                entryDate = CalendarDate(2025, month, day).toIsoString(),
                createdAt = 1_690_000_000_000L + i,
                updatedAt = 1_690_000_000_000L + i * 2L,
            )
        }
        source.database.entryDao().insertEntries(bulkEntries)

        val backupFile = tempFolder.newFile("full.journalbackup")
        val pass = "my-strong-journal-passphrase"
        val exportResult = source.manager.exportToFile(backupFile, pass.toCharArray())
        assertEquals(2_000, exportResult.entryCount)
        assertEquals(2, exportResult.tagCount)
        val savedSettings = source.settings.settings.first()
        assertEquals(exportResult.createdAt, savedSettings.lastBackupAt)
        assertEquals(2_000, savedSettings.lastBackupEntryCount)

        // Inspect raw ZIP entries to verify attachments/ exists and no security fields leak.
        val zipEntryNames = mutableListOf<String>()
        var rawDataJson = ""
        fastCrypto.openDecryptingStream(FileInputStream(backupFile).buffered(), pass.toCharArray()).use { gcm ->
            val zis = ZipInputStream(gcm)
            while (true) {
                val entry = zis.nextEntry ?: break
                zipEntryNames.add(entry.name)
                if (entry.name == BackupArchive.DATA_ENTRY) {
                    val baos = ByteArrayOutputStream()
                    zis.copyTo(baos)
                    rawDataJson = baos.toString(Charsets.UTF_8.name())
                }
                zis.closeEntry()
            }
            gcm.drainAndVerifyEof()
        }
        assertTrue(zipEntryNames.contains("manifest.json"))
        assertTrue(zipEntryNames.contains("data.json"))
        assertTrue(zipEntryNames.contains("attachments/"))
        assertFalse(rawDataJson.contains("biometricEnabled"))
        assertFalse(rawDataJson.contains("allowScreenshots"))
        assertFalse(rawDataJson.contains("pinHash"))
        assertFalse(rawDataJson.contains("PBKDF2"))

        // Restore onto a brand-new device.
        val target = newDevice()
        val parsed = target.manager.inspectFile(backupFile, pass.toCharArray())
        assertEquals(2_000, parsed.preview.entryCount)
        assertEquals(2, parsed.preview.tagCount)
        assertEquals(CalendarDate(2025, 1, 1), parsed.preview.earliestDate)
        assertEquals(CalendarDate(2026, 12, 17), parsed.preview.latestDate)

        target.manager.applyRestore(parsed, RestoreMode.MERGE, applyTheme = true)

        val sourceEntries = source.repository.observeEntries().first().associateBy { it.uuid }
        val targetEntries = target.repository.observeEntries().first().associateBy { it.uuid }
        assertEquals(sourceEntries.keys, targetEntries.keys)
        for ((uuid, expected) in sourceEntries) {
            val actual = targetEntries.getValue(uuid)
            assertEquals(expected.title, actual.title)
            assertEquals(expected.body, actual.body)
            assertEquals(expected.mood, actual.mood)
            assertEquals(expected.entryDate, actual.entryDate)
            assertEquals(expected.tags, actual.tags)
            assertEquals(expected.createdAt, actual.createdAt)
            assertEquals(expected.updatedAt, actual.updatedAt)
        }

        // Theme transferred, security settings untouched.
        val targetSettings = target.settings.settings.first()
        assertEquals(ThemeMode.DARK, targetSettings.themeMode)
        assertTrue(targetSettings.dynamicColor)
        assertFalse(targetSettings.biometricEnabled)
        assertFalse(targetSettings.allowScreenshots)

        // FTS index works after restore.
        assertEquals(1, target.repository.searchEntries("zebra1999").size)
        assertEquals(1, target.repository.searchEntries("gratitude").size)
    }

    @Test
    fun merge_addsMissingKeepsNewerNeverDeletesAndDeduplicatesSameNameTags() = runBlocking {
        val deviceA = newDevice()
        val sharedOldUuid = UUID.randomUUID().toString()
        val sharedNewUuid = UUID.randomUUID().toString()
        val onlyInBackupUuid = UUID.randomUUID().toString()

        deviceA.database.entryDao().insertEntry(
            EntryEntity(
                uuid = sharedOldUuid,
                title = "Backup is newer",
                body = "Updated on phone A with lantern",
                mood = 5,
                entryDate = "2026-12-10",
                createdAt = 100L,
                updatedAt = 500L,
            ),
        )
        deviceA.database.entryDao().insertEntry(
            EntryEntity(
                uuid = sharedNewUuid,
                title = "Backup is older",
                body = "Stale version",
                mood = 1,
                entryDate = "2026-12-11",
                createdAt = 100L,
                updatedAt = 200L,
            ),
        )
        deviceA.database.entryDao().insertEntry(
            EntryEntity(
                uuid = onlyInBackupUuid,
                title = "Only in backup",
                body = "Brought over from backup with pinecone",
                mood = 4,
                entryDate = "2026-12-12",
                createdAt = 100L,
                updatedAt = 300L,
            ),
        )
        // Add a tag created on device A.
        val idForTag = deviceA.database.entryDao().findEntryByUuid(onlyInBackupUuid)!!.id
        deviceA.repository.updateEntry(
            entryId = idForTag,
            title = "Only in backup",
            body = "Brought over from backup with pinecone",
            mood = Mood.GOOD,
            entryDate = CalendarDate(2026, 12, 12),
            tags = listOf("Travel"),
        )

        val backupFile = tempFolder.newFile("merge.journalbackup")
        deviceA.manager.exportToFile(backupFile, "merge-passphrase-123".toCharArray())

        val deviceB = newDevice()
        deviceB.database.entryDao().insertEntry(
            EntryEntity(
                uuid = sharedOldUuid,
                title = "Local is older",
                body = "Old local copy",
                mood = 2,
                entryDate = "2026-12-10",
                createdAt = 100L,
                updatedAt = 250L,
            ),
        )
        deviceB.database.entryDao().insertEntry(
            EntryEntity(
                uuid = sharedNewUuid,
                title = "Local is newer",
                body = "Keep this version with compass",
                mood = 4,
                entryDate = "2026-12-11",
                createdAt = 100L,
                updatedAt = 900L,
            ),
        )
        // Local-only entry and same-name tag with a different UUID.
        val localOnlyId = deviceB.repository.createEntry(
            title = "Local only",
            body = "Must never be deleted",
            mood = Mood.STEADY,
            entryDate = CalendarDate(2026, 12, 15),
            tags = listOf("travel"),
        )
        val localOnlyUuid = deviceB.repository.getEntry(localOnlyId)!!.uuid

        val parsed = deviceB.manager.inspectFile(backupFile, "merge-passphrase-123".toCharArray())
        val result = deviceB.manager.applyRestore(parsed, RestoreMode.MERGE)
        assertEquals(1, result.addedCount)
        assertEquals(1, result.updatedCount)
        assertEquals(1, result.unchangedCount)
        assertEquals(4, result.totalEntries)

        val byUuid = deviceB.repository.observeEntries().first().associateBy { it.uuid }
        assertEquals(4, byUuid.size)
        assertEquals("Backup is newer", byUuid.getValue(sharedOldUuid).title)
        assertEquals("Local is newer", byUuid.getValue(sharedNewUuid).title)
        assertEquals("Only in backup", byUuid.getValue(onlyInBackupUuid).title)
        assertEquals("Local only", byUuid.getValue(localOnlyUuid).title)

        // Only one "travel" tag row exists, attached to both entries.
        assertEquals(1, deviceB.database.entryDao().getAllTagsOnce().size)
        assertEquals(1, deviceB.repository.searchEntries("lantern").size)
        assertEquals(1, deviceB.repository.searchEntries("compass").size)
        assertEquals(1, deviceB.repository.searchEntries("pinecone").size)
        assertEquals(2, deviceB.repository.searchEntries("travel").size)
    }

    @Test
    fun replace_matchesBackupExactlySavesSafetySnapshotAndUndoRestoresPrior() = runBlocking {
        val source = newDevice()
        source.settings.setThemeMode(ThemeMode.DARK)
        source.repository.createEntry(
            title = "From backup",
            body = "Fresh sunrise meadow",
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 12, 1),
            tags = listOf("Morning"),
        )
        val backupFile = tempFolder.newFile("replace.journalbackup")
        source.manager.exportToFile(backupFile, "replace-passphrase-99".toCharArray())

        val target = newDevice()
        target.settings.setThemeMode(ThemeMode.LIGHT)
        target.repository.createEntry(
            title = "Before replace",
            body = "Original harbour fog",
            mood = Mood.LOW,
            entryDate = CalendarDate(2026, 11, 20),
            tags = listOf("Coast"),
        )
        target.repository.saveDraft(
            entryId = null,
            title = "Unsaved draft",
            body = "Draft text",
            mood = Mood.STEADY,
            entryDate = CalendarDate(2026, 11, 21),
            tags = emptyList(),
        )

        val parsed = target.manager.inspectFile(backupFile, "replace-passphrase-99".toCharArray())
        target.manager.applyRestore(parsed, RestoreMode.REPLACE)

        val afterReplace = target.repository.observeEntries().first()
        assertEquals(listOf("From backup"), afterReplace.map { it.title })
        assertEquals(null, target.repository.getDraft(null))
        assertEquals(ThemeMode.DARK, target.settings.settings.first().themeMode)
        assertEquals(1, target.repository.searchEntries("meadow").size)
        assertTrue(target.repository.searchEntries("harbour").isEmpty())
        assertTrue(target.manager.hasSafetySnapshot())
        assertNotNull(target.settings.settings.first().safetySnapshotAt)

        // Undo brings back original journal and theme, and removes snapshot.
        target.manager.undoLastRestore()
        val afterUndo = target.repository.observeEntries().first()
        assertEquals(listOf("Before replace"), afterUndo.map { it.title })
        assertEquals(ThemeMode.LIGHT, target.settings.settings.first().themeMode)
        assertEquals(1, target.repository.searchEntries("harbour").size)
        assertTrue(target.repository.searchEntries("meadow").isEmpty())
        assertFalse(target.manager.hasSafetySnapshot())
        assertEquals(null, target.settings.settings.first().safetySnapshotAt)
    }

    @Test
    fun restoreFailurePartwayThrough_rollsBackCompletely() = runBlocking {
        val source = newDevice()
        source.repository.createEntry(
            title = "Incoming entry",
            body = "Should be rolled back",
            mood = Mood.GOOD,
            entryDate = CalendarDate(2026, 12, 10),
            tags = emptyList(),
        )
        val backupFile = tempFolder.newFile("rollback.journalbackup")
        source.manager.exportToFile(backupFile, "rollback-passphrase-1".toCharArray())

        val target = newDevice()
        target.repository.createEntry(
            title = "Existing safe entry",
            body = "Must stay untouched orchard",
            mood = Mood.STEADY,
            entryDate = CalendarDate(2026, 12, 1),
            tags = listOf("Safe"),
        )
        val parsed = target.manager.inspectFile(backupFile, "rollback-passphrase-1".toCharArray())

        try {
            target.manager.applyRestore(
                parsed = parsed,
                mode = RestoreMode.REPLACE,
                onBeforeCommitForTest = { throw IllegalStateException("Simulated disk failure") },
            )
            fail("Expected simulated failure to be thrown")
        } catch (_: IllegalStateException) {
            // Expected.
        }

        val entries = target.repository.observeEntries().first()
        assertEquals(listOf("Existing safe entry"), entries.map { it.title })
        assertEquals(1, target.repository.searchEntries("orchard").size)
        assertFalse(target.manager.hasSafetySnapshot())
        assertEquals(null, target.settings.settings.first().safetySnapshotAt)
    }

    @Test
    fun suggestedFileName_matchesRequiredPattern() {
        assertEquals(
            "journal-backup-2026-02-09.journalbackup",
            BackupManager.suggestedBackupFileName(CalendarDate(2026, 2, 9)),
        )
    }

    private fun wrapInMemory(plain: ByteArray, aad: ByteArray): ByteArray {
        val iv = ByteArray(12).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(testKey, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        val ct = cipher.doFinal(plain)
        return ByteBuffer.allocate(1 + iv.size + ct.size).put(iv.size.toByte()).put(iv).put(ct).array()
    }

    private fun unwrapInMemory(payload: ByteArray, aad: ByteArray): ByteArray {
        val ivLen = payload[0].toInt() and 0xFF
        val iv = payload.copyOfRange(1, 1 + ivLen)
        val ct = payload.copyOfRange(1 + ivLen, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(testKey, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(ct)
    }
}
