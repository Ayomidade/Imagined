package com.ayomidade.journal.android.backup

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.EntryEntity
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.data.local.TemplateEntity
import com.ayomidade.journal.android.data.local.TemplateRepository
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.PinToggleResult
import com.ayomidade.journal.android.model.ThemeMode
import com.ayomidade.journal.android.model.WeekStart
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
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class BackupV3Test {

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
        val templateRepo: TemplateRepository,
        val settings: SettingsRepository,
        val manager: BackupManager,
        val afterRestoreCount: AtomicInteger,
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
        val dsFile = File(tempFolder.root, "settings_v3_${UUID.randomUUID()}.preferences_pb")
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
            ioDispatcher = Dispatchers.Unconfined,
        )
        val templateRepo = TemplateRepository(
            database = db,
            clockMillis = clock,
            ioDispatcher = Dispatchers.Unconfined,
        )
        val snapshotStore = SafetySnapshotStore(
            snapshotFile = File(noBackup, "safety_snapshot.bin"),
            wrapKey = SnapshotKeyWrapper { plain, aad -> wrapAes(wrapSecret, plain, aad) },
            unwrapKey = SnapshotKeyUnwrapper { payload, aad -> unwrapAes(wrapSecret, payload, aad) },
        )
        val afterRestoreCount = AtomicInteger(0)
        val manager = BackupManager(
            context = wrapped,
            database = db,
            settingsRepository = settings,
            crypto = fastCrypto,
            safetySnapshotStore = snapshotStore,
            mediaStore = mediaStore,
            attachmentRepository = attachmentRepo,
            mediaBitmapCache = bitmapCache,
            appVersion = "1.5-test",
            ioDispatcher = Dispatchers.Unconfined,
            clockMillis = clock,
            todayProvider = { CalendarDate(2026, 12, 17) },
            onAfterRestore = { afterRestoreCount.incrementAndGet() },
        )
        return Device(db, journalRepo, templateRepo, settings, manager, afterRestoreCount)
    }

    @Test
    fun v3RoundTrip_restoresPinnedAtTemplatesSettingsAndUndo() = runBlocking {
        var now = 1_750_000_000_000L
        val source = newDevice { now.also { now += 1_000L } }

        val pinnedId = source.journalRepo.createEntry(
            title = "Pinned note",
            body = "Important reflection.",
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 12, 16),
            tags = listOf("Focus"),
        )
        assertEquals(PinToggleResult.Pinned, source.journalRepo.togglePin(pinnedId))
        val expectedPinnedAt = source.journalRepo.getEntry(pinnedId)!!.pinnedAt
        assertNotNull(expectedPinnedAt)

        source.journalRepo.createEntry(
            title = "Regular note",
            body = "Everyday log.",
            mood = Mood.STEADY,
            entryDate = CalendarDate(2026, 12, 17),
            tags = emptyList(),
        )

        source.templateRepo.createTemplate("Morning pages", "Grateful for:\n\nIntention:")
        source.templateRepo.createTemplate("Weekly review", "Wins:\n\nNext week:")
        // Reorder so Weekly review comes first.
        assertTrue(source.templateRepo.moveTemplate(1, 0))
        val sourceTemplates = source.templateRepo.getTemplatesOnce()
        assertEquals(listOf("Weekly review", "Morning pages"), sourceTemplates.map { it.name })

        source.settings.setThemeMode(ThemeMode.DARK)
        source.settings.setDynamicColor(true)
        source.settings.setWeekStart(WeekStart.SUNDAY)
        source.settings.setShowPromptOfTheDay(false)
        source.settings.setShowOnThisDay(false)
        source.settings.setShowStreaks(false)
        source.settings.setWritingReminderEnabled(true)
        source.settings.setWritingReminderTime(9, 15)
        source.settings.setWritingReminderDays(setOf(1, 3, 5))
        source.settings.setBackupReminderEnabled(true)

        // Security and local-only fields must never be exported.
        source.settings.setBiometricEnabled(true)
        source.settings.setAllowScreenshots(true)
        source.settings.updateReminderSnapshot(writtenTodayDateIso = "2026-12-17", cachedEntryCount = 2)
        source.settings.setLastBackupNotificationDate("2026-12-17")

        val backupFile = File(tempFolder.root, "v3_roundtrip.journalbackup")
        val pass = "velora-v3-passphrase-123"
        val exportResult = source.manager.exportToFile(backupFile, pass.toCharArray())
        assertEquals(2, exportResult.entryCount)

        // Decrypt raw data.json and confirm excluded keys never appear.
        val rawDataJson = readZipEntryText(backupFile, pass, "data.json")
        val forbiddenKeys = listOf(
            "biometricEnabled",
            "allowScreenshots",
            "writtenToday",
            "cachedEntryCount",
            "lastBackupNotification",
            "pinHash",
            "notificationPermission",
        )
        for (key in forbiddenKeys) {
            assertFalse("Unexpected key $key in exported data.json", rawDataJson.contains(key))
        }

        // Prepare target with distinct local data and settings.
        val target = newDevice { 1_800_000_000_000L }
        target.journalRepo.createEntry(
            title = "Local entry",
            body = "Before replace.",
            mood = Mood.LOW,
            entryDate = CalendarDate(2026, 11, 1),
            tags = emptyList(),
        )
        target.templateRepo.createTemplate("Local template", "Body local")
        target.settings.setThemeMode(ThemeMode.LIGHT)
        target.settings.setDynamicColor(false)
        target.settings.setWeekStart(WeekStart.MONDAY)
        target.settings.setShowPromptOfTheDay(true)
        target.settings.setShowOnThisDay(true)
        target.settings.setShowStreaks(true)
        target.settings.setWritingReminderEnabled(false)
        target.settings.setWritingReminderTime(20, 0)
        target.settings.setWritingReminderDays(setOf(1, 2, 3, 4, 5, 6, 7))
        target.settings.setBackupReminderEnabled(false)
        target.settings.setBiometricEnabled(false)
        target.settings.setAllowScreenshots(false)

        val parsed = target.manager.inspectFile(backupFile, pass.toCharArray())
        assertEquals(4, parsed.manifest.formatVersion)
        assertEquals(2, parsed.manifest.templateCount)

        target.manager.applyRestore(parsed, RestoreMode.REPLACE, applyTheme = true)
        assertEquals(1, target.afterRestoreCount.get())

        val restoredEntries = target.journalRepo.observeEntries().first().associateBy { it.title }
        assertEquals(setOf("Pinned note", "Regular note"), restoredEntries.keys)
        assertEquals(expectedPinnedAt, restoredEntries["Pinned note"]?.pinnedAt)
        assertNull(restoredEntries["Regular note"]?.pinnedAt)

        val restoredTemplates = target.templateRepo.getTemplatesOnce()
        assertEquals(sourceTemplates.map { it.uuid }, restoredTemplates.map { it.uuid })
        assertEquals(sourceTemplates.map { it.name }, restoredTemplates.map { it.name })
        assertEquals(sourceTemplates.map { it.body }, restoredTemplates.map { it.body })
        assertEquals(sourceTemplates.map { it.sortOrder }, restoredTemplates.map { it.sortOrder })

        val restoredSettings = target.settings.settings.first()
        assertEquals(ThemeMode.DARK, restoredSettings.themeMode)
        assertTrue(restoredSettings.dynamicColor)
        assertEquals(WeekStart.SUNDAY, restoredSettings.weekStart)
        assertFalse(restoredSettings.showPromptOfTheDay)
        assertFalse(restoredSettings.showOnThisDay)
        assertFalse(restoredSettings.showStreaks)
        assertTrue(restoredSettings.writingReminderEnabled)
        assertEquals(9, restoredSettings.writingReminderHour)
        assertEquals(15, restoredSettings.writingReminderMinute)
        assertEquals(setOf(1, 3, 5), restoredSettings.writingReminderDays)
        assertTrue(restoredSettings.backupReminderEnabled)
        // Security settings remain unchanged.
        assertFalse(restoredSettings.biometricEnabled)
        assertFalse(restoredSettings.allowScreenshots)

        // Undo restores target's previous entry, template, and non-security settings.
        val undone = target.manager.undoLastRestore()
        assertNotNull(undone)
        assertEquals(2, target.afterRestoreCount.get())
        assertEquals(listOf("Local entry"), target.journalRepo.observeEntries().first().map { it.title })
        assertEquals(listOf("Local template"), target.templateRepo.getTemplatesOnce().map { it.name })

        val afterUndo = target.settings.settings.first()
        assertEquals(ThemeMode.LIGHT, afterUndo.themeMode)
        assertFalse(afterUndo.dynamicColor)
        assertEquals(WeekStart.MONDAY, afterUndo.weekStart)
        assertTrue(afterUndo.showPromptOfTheDay)
        assertTrue(afterUndo.showOnThisDay)
        assertTrue(afterUndo.showStreaks)
        assertFalse(afterUndo.writingReminderEnabled)
        assertEquals(20, afterUndo.writingReminderHour)
        assertEquals(0, afterUndo.writingReminderMinute)
        assertEquals(setOf(1, 2, 3, 4, 5, 6, 7), afterUndo.writingReminderDays)
        assertFalse(afterUndo.backupReminderEnabled)
    }

    @Test
    fun v3Merge_keepsNewerUpdatedAtForEntriesAndTemplatesAndAllowsOverFiveCombinedPins() = runBlocking {
        val sharedEntryUuid = UUID.randomUUID().toString()
        val sharedTemplateUuid = UUID.randomUUID().toString()
        val sourceOnlyTemplateUuid = UUID.randomUUID().toString()
        val targetOnlyTemplateUuid = UUID.randomUUID().toString()

        val source = newDevice()
        for (i in 1..3) {
            source.database.entryDao().insertEntry(
                EntryEntity(
                    title = "Source pinned $i",
                    body = "Body $i",
                    mood = 4,
                    entryDate = "2026-12-0$i",
                    createdAt = 1_000L + i,
                    updatedAt = 2_000L + i,
                    pinnedAt = 3_000L + i,
                ),
            )
        }
        // Shared entry is newer on source and unpinned.
        source.database.entryDao().insertEntry(
            EntryEntity(
                uuid = sharedEntryUuid,
                title = "Shared entry newer",
                body = "Newer text",
                mood = 5,
                entryDate = "2026-12-10",
                createdAt = 1_000L,
                updatedAt = 5_000L,
                pinnedAt = null,
            ),
        )
        source.database.templateDao().insert(
            TemplateEntity(
                uuid = sharedTemplateUuid,
                name = "Updated Template",
                body = "Updated body",
                createdAt = 1_000L,
                updatedAt = 6_000L,
                sortOrder = 0,
            ),
        )
        source.database.templateDao().insert(
            TemplateEntity(
                uuid = sourceOnlyTemplateUuid,
                name = "Source Only",
                body = "From source",
                createdAt = 1_500L,
                updatedAt = 1_500L,
                sortOrder = 1,
            ),
        )
        source.settings.setThemeMode(ThemeMode.DARK)
        source.settings.setWeekStart(WeekStart.SUNDAY)
        source.settings.setShowStreaks(false)

        val backupFile = File(tempFolder.root, "v3_merge.journalbackup")
        val pass = "velora-merge-passphrase-1"
        source.manager.exportToFile(backupFile, pass.toCharArray())

        val target = newDevice()
        for (i in 1..3) {
            target.database.entryDao().insertEntry(
                EntryEntity(
                    title = "Target pinned $i",
                    body = "Target body $i",
                    mood = 3,
                    entryDate = "2026-11-0$i",
                    createdAt = 1_000L + i,
                    updatedAt = 2_000L + i,
                    pinnedAt = 4_000L + i,
                ),
            )
        }
        // Shared entry is older on target and pinned.
        target.database.entryDao().insertEntry(
            EntryEntity(
                uuid = sharedEntryUuid,
                title = "Shared entry older",
                body = "Older text",
                mood = 2,
                entryDate = "2026-12-10",
                createdAt = 1_000L,
                updatedAt = 1_000L,
                pinnedAt = 1_000L,
            ),
        )
        val unpinnedCandidateId = target.journalRepo.createEntry(
            title = "Unpinned extra",
            body = "Cannot pin while 6 are pinned.",
            mood = Mood.STEADY,
            entryDate = CalendarDate(2026, 12, 15),
            tags = emptyList(),
        )
        target.database.templateDao().insert(
            TemplateEntity(
                uuid = sharedTemplateUuid,
                name = "Old Template",
                body = "Old body",
                createdAt = 1_000L,
                updatedAt = 1_000L,
                sortOrder = 0,
            ),
        )
        target.database.templateDao().insert(
            TemplateEntity(
                uuid = targetOnlyTemplateUuid,
                name = "Target Only",
                body = "From target",
                createdAt = 1_200L,
                updatedAt = 1_200L,
                sortOrder = 1,
            ),
        )
        target.settings.setThemeMode(ThemeMode.LIGHT)
        target.settings.setWeekStart(WeekStart.MONDAY)
        target.settings.setShowStreaks(true)

        val parsed = target.manager.inspectFile(backupFile, pass.toCharArray())
        target.manager.applyRestore(parsed, RestoreMode.MERGE, applyTheme = false)
        assertEquals(1, target.afterRestoreCount.get())

        val allEntries = target.journalRepo.observeEntries().first()
        assertEquals(8, allEntries.size)
        val shared = allEntries.first { it.uuid == sharedEntryUuid }
        assertEquals("Shared entry newer", shared.title)
        assertNull(shared.pinnedAt)

        val pinned = target.journalRepo.observePinnedEntries().first()
        assertEquals(6, pinned.size)
        assertEquals(PinToggleResult.LimitReached, target.journalRepo.togglePin(unpinnedCandidateId))

        val templatesByUuid = target.templateRepo.getTemplatesOnce().associateBy { it.uuid }
        assertEquals(3, templatesByUuid.size)
        assertEquals("Updated Template", templatesByUuid[sharedTemplateUuid]?.name)
        assertEquals("Source Only", templatesByUuid[sourceOnlyTemplateUuid]?.name)
        assertEquals("Target Only", templatesByUuid[targetOnlyTemplateUuid]?.name)

        // Target settings stay untouched during merge with applyTheme = false.
        val targetSettings = target.settings.settings.first()
        assertEquals(ThemeMode.LIGHT, targetSettings.themeMode)
        assertEquals(WeekStart.MONDAY, targetSettings.weekStart)
        assertTrue(targetSettings.showStreaks)
    }

    @Test
    fun legacyV1AndV2_restoreCleanly() = runBlocking {
        val pass = "legacy-compat-pass-123"
        val v1Uuid = UUID.randomUUID().toString()
        val v1File = writeCraftedBackup(
            name = "crafted_v1.journalbackup",
            pass = pass,
            headerVersion = 1,
            manifestJson = """{"formatVersion":1,"appVersion":"1.0.0","schemaVersion":2,"createdAt":1700000000000,"entryCount":1,"tagCount":0,"attachmentCount":0}""",
            dataJson = """{"entries":[{"uuid":"$v1Uuid","title":"V1 entry","body":"Body v1","mood":4,"entryDate":"2025-01-10","createdAt":1000,"updatedAt":1000}],"tags":[],"entryTags":[]}""",
        )

        val v2Uuid = UUID.randomUUID().toString()
        val v2File = writeCraftedBackup(
            name = "crafted_v2.journalbackup",
            pass = pass,
            headerVersion = 2,
            manifestJson = """{"formatVersion":2,"appVersion":"1.4.0","schemaVersion":4,"createdAt":1720000000000,"entryCount":1,"tagCount":0,"attachmentCount":0,"totalAttachmentBytes":0,"attachments":[]}""",
            dataJson = """{"entries":[{"uuid":"$v2Uuid","title":"V2 entry","body":"Body v2","mood":3,"entryDate":"2026-06-20","createdAt":2000,"updatedAt":2000}],"tags":[],"entryTags":[]}""",
        )

        val target = newDevice()
        val parsedV1 = target.manager.inspectFile(v1File, pass.toCharArray())
        assertEquals(1, parsedV1.manifest.formatVersion)
        assertNull(parsedV1.manifest.templateCount)
        target.manager.applyRestore(parsedV1, RestoreMode.MERGE)

        val parsedV2 = target.manager.inspectFile(v2File, pass.toCharArray())
        assertEquals(2, parsedV2.manifest.formatVersion)
        assertNull(parsedV2.manifest.templateCount)
        target.manager.applyRestore(parsedV2, RestoreMode.MERGE)

        val titles = target.journalRepo.observeEntries().first().map { it.title }.toSet()
        assertEquals(setOf("V1 entry", "V2 entry"), titles)
        assertTrue(target.templateRepo.getTemplatesOnce().isEmpty())
    }

    @Test
    fun unsupportedV5_andInvalidManifestOrSettings_rejected() = runBlocking {
        val pass = "invalid-check-pass-123"
        val target = newDevice()

        // 1. Header format version 5 -> UnsupportedVersion(5).
        val v5File = writeCraftedBackup(
            name = "future_v5.journalbackup",
            pass = pass,
            headerVersion = 5,
            manifestJson = """{"formatVersion":5,"appVersion":"2.0.0","schemaVersion":6,"createdAt":1750000000000,"entryCount":0,"tagCount":0,"attachmentCount":0,"templateCount":0}""",
            dataJson = """{"entries":[],"tags":[],"entryTags":[],"templates":[]}""",
        )
        try {
            target.manager.inspectFile(v5File, pass.toCharArray())
            fail("Expected UnsupportedVersion for format v5")
        } catch (e: BackupException.UnsupportedVersion) {
            assertEquals(5, e.version)
        }

        // 2. Mismatched templateCount -> CorruptFile.
        val badCountFile = writeCraftedBackup(
            name = "bad_template_count.journalbackup",
            pass = pass,
            headerVersion = 3,
            manifestJson = """{"formatVersion":3,"appVersion":"1.5.0","schemaVersion":5,"createdAt":1750000000000,"entryCount":0,"tagCount":0,"attachmentCount":0,"templateCount":2}""",
            dataJson = """{"entries":[],"tags":[],"entryTags":[],"templates":[]}""",
        )
        try {
            target.manager.inspectFile(badCountFile, pass.toCharArray())
            fail("Expected CorruptFile for mismatched templateCount")
        } catch (_: BackupException.CorruptFile) {
            // Expected.
        }

        // 3. Invalid writingReminderHour = 25 -> CorruptFile.
        val badSettingsFile = writeCraftedBackup(
            name = "bad_settings.journalbackup",
            pass = pass,
            headerVersion = 3,
            manifestJson = """{"formatVersion":3,"appVersion":"1.5.0","schemaVersion":5,"createdAt":1750000000000,"entryCount":0,"tagCount":0,"attachmentCount":0,"templateCount":0}""",
            dataJson = """{"entries":[],"tags":[],"entryTags":[],"templates":[],"settings":{"writingReminderHour":25}}""",
        )
        try {
            target.manager.inspectFile(badSettingsFile, pass.toCharArray())
            fail("Expected CorruptFile for invalid writingReminderHour")
        } catch (_: BackupException.CorruptFile) {
            // Expected.
        }
    }

    private fun writeCraftedBackup(
        name: String,
        pass: String,
        headerVersion: Int,
        manifestJson: String,
        dataJson: String,
    ): File {
        val file = File(tempFolder.root, name)
        FileOutputStream(file).use { raw ->
            fastCrypto.openEncryptingStream(raw, pass.toCharArray(), formatVersion = headerVersion).use { gcm ->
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
        return file
    }

    private fun readZipEntryText(file: File, pass: String, entryName: String): String {
        FileInputStream(file).use { raw ->
            fastCrypto.openDecryptingStream(raw, pass.toCharArray()).use { gcm ->
                ZipInputStream(gcm).use { zis ->
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        if (entry.name == entryName) {
                            return zis.readBytes().toString(Charsets.UTF_8)
                        }
                        zis.closeEntry()
                    }
                }
            }
        }
        error("Entry $entryName not found in ${file.name}")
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
