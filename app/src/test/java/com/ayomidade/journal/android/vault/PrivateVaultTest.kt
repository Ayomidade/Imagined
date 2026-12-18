package com.ayomidade.journal.android.vault

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.backup.BackupCrypto
import com.ayomidade.journal.android.backup.BackupManager
import com.ayomidade.journal.android.backup.RestoreMode
import com.ayomidade.journal.android.backup.SafetySnapshotStore
import com.ayomidade.journal.android.backup.SnapshotKeyUnwrapper
import com.ayomidade.journal.android.backup.SnapshotKeyWrapper
import com.ayomidade.journal.android.data.local.AttachmentEntity
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.insights.InsightsRepository
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.EntryVisibilityFilter
import com.ayomidade.journal.android.model.JournalYearMonth
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.PinToggleResult
import com.ayomidade.journal.android.model.WeekStart
import com.ayomidade.journal.android.security.AppLockManager
import com.ayomidade.journal.android.security.KeystoreCrypto
import com.ayomidade.journal.android.security.PinCheckResult
import com.ayomidade.journal.android.security.PinHasher
import com.ayomidade.journal.android.security.PinVault
import com.ayomidade.journal.android.security.PrivateVaultManager
import com.ayomidade.journal.android.security.VaultChangePinResult
import com.ayomidade.journal.android.security.VaultPinSetupResult
import com.ayomidade.journal.android.security.VaultState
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
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class PrivateVaultTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var baseContext: Context
    private val databases = mutableListOf<JournalDatabase>()
    private val scopes = mutableListOf<CoroutineScope>()
    private val random = SecureRandom()

    private val fastHasher = PinHasher(
        targetDurationMs = 1L,
        minIterations = 100,
        maxIterations = 100,
        probeIterations = 50,
    )
    private val fastBackupCrypto = BackupCrypto(
        defaultIterations = 200,
        minIterations = 200,
        defaultChunkSize = 65_536,
    )

    private class FakeKeystoreCrypto(private val secret: ByteArray, alias: String) : KeystoreCrypto(alias) {
        private val rng = SecureRandom()
        override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray {
            val iv = ByteArray(12).also(rng::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(secret, "AES"), GCMParameterSpec(128, iv))
            if (associatedData.isNotEmpty()) cipher.updateAAD(associatedData)
            val ct = cipher.doFinal(plaintext)
            return ByteBuffer.allocate(1 + iv.size + ct.size).put(iv.size.toByte()).put(iv).put(ct).array()
        }

        override fun decrypt(payload: ByteArray, associatedData: ByteArray): ByteArray {
            val ivLen = payload[0].toInt() and 0xFF
            val iv = payload.copyOfRange(1, 1 + ivLen)
            val ct = payload.copyOfRange(1 + ivLen, payload.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(secret, "AES"), GCMParameterSpec(128, iv))
            if (associatedData.isNotEmpty()) cipher.updateAAD(associatedData)
            return cipher.doFinal(ct)
        }
    }

    private class Device(
        val noBackupDir: File,
        val db: JournalDatabase,
        val repo: JournalRepository,
        val insights: InsightsRepository,
        val settings: SettingsRepository,
        val mediaStore: MediaStore,
        val mainLock: AppLockManager,
        val vault: PrivateVaultManager,
        val backup: BackupManager,
        val vaultFile: File,
        val purgedUuids: MutableList<String>,
        var elapsedMs: Long,
        var epochMs: Long,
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

    private fun newDevice(): Device {
        val noBackup = tempFolder.newFolder("nb_${System.nanoTime()}")
        val cache = tempFolder.newFolder("c_${System.nanoTime()}")
        val wrapped = object : ContextWrapper(baseContext) {
            override fun getNoBackupFilesDir(): File = noBackup
            override fun getCacheDir(): File = cache
            override fun getApplicationContext(): Context = this
        }
        val mainSecret = ByteArray(32).also(random::nextBytes)
        val vaultSecret = ByteArray(32).also(random::nextBytes)
        val mediaSecret = ByteArray(32).also(random::nextBytes)

        val db = JournalDatabase.buildInMemory(wrapped).also(databases::add)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also(scopes::add)
        val dsFile = File(tempFolder.root, "settings_vault_${UUID.randomUUID()}.preferences_pb")
        val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { dsFile })

        var holder: Device? = null
        val elapsed: () -> Long = { holder?.elapsedMs ?: 10_000L }
        val epoch: () -> Long = { holder?.epochMs ?: 1_760_000_000_000L }

        val mainPinVault = PinVault(
            context = wrapped,
            crypto = FakeKeystoreCrypto(mainSecret, "main"),
            fileName = "main_pin.bin",
            aad = "main".toByteArray(),
        )
        val vaultFileName = "vault_pin.bin"
        val vaultPinVault = PinVault(
            context = wrapped,
            crypto = FakeKeystoreCrypto(vaultSecret, "vault"),
            fileName = vaultFileName,
            aad = "vault".toByteArray(),
        )
        val mainLock = AppLockManager(
            context = wrapped,
            pinVault = mainPinVault,
            pinHasher = fastHasher,
            settingsRepository = settings,
            ioDispatcher = Dispatchers.Unconfined,
            elapsedRealtimeProvider = elapsed,
            epochMillisProvider = epoch,
        )
        val vault = PrivateVaultManager(
            context = wrapped,
            pinVault = vaultPinVault,
            pinHasher = fastHasher,
            ioDispatcher = Dispatchers.Unconfined,
            elapsedRealtimeProvider = elapsed,
            epochMillisProvider = epoch,
        )

        val mediaCrypto = FakeKeystoreCrypto(mediaSecret, "media")
        val keyManager = MediaKeyManager(
            context = wrapped,
            wrapKey = { p, a -> mediaCrypto.encrypt(p, a) },
            unwrapKey = { p, a -> mediaCrypto.decrypt(p, a) },
        )
        val mediaStore = MediaStore(
            context = wrapped,
            keyManager = keyManager,
            chunkSize = 4096,
            freeSpaceProvider = { 1024L * 1024L * 1024L },
        )
        val bitmapCache = MediaBitmapCache(mediaStore)
        val attachmentRepo = AttachmentRepository(
            context = wrapped,
            database = db,
            mediaStore = mediaStore,
            bitmapCache = bitmapCache,
            ioDispatcher = Dispatchers.Unconfined,
            clockMillis = epoch,
        )
        val purged = mutableListOf<String>()
        val repo = JournalRepository(
            database = db,
            clockMillis = epoch,
            onAttachmentsPurged = { uuids ->
                purged.addAll(uuids)
                attachmentRepo.purgeFiles(uuids)
            },
            ioDispatcher = Dispatchers.Unconfined,
        )
        val insights = InsightsRepository(database = db, ioDispatcher = Dispatchers.Unconfined)
        val snapshotStore = SafetySnapshotStore(
            snapshotFile = File(noBackup, "safety.bin"),
            wrapKey = SnapshotKeyWrapper { p, a -> mediaCrypto.encrypt(p, a) },
            unwrapKey = SnapshotKeyUnwrapper { p, a -> mediaCrypto.decrypt(p, a) },
        )
        val backup = BackupManager(
            context = wrapped,
            database = db,
            settingsRepository = settings,
            crypto = fastBackupCrypto,
            safetySnapshotStore = snapshotStore,
            mediaStore = mediaStore,
            attachmentRepository = attachmentRepo,
            mediaBitmapCache = bitmapCache,
            appVersion = "1.6-test",
            ioDispatcher = Dispatchers.Unconfined,
            clockMillis = epoch,
            todayProvider = { CalendarDate(2026, 12, 18) },
        )
        return Device(
            noBackupDir = noBackup,
            db = db,
            repo = repo,
            insights = insights,
            settings = settings,
            mediaStore = mediaStore,
            mainLock = mainLock,
            vault = vault,
            backup = backup,
            vaultFile = File(noBackup, vaultFileName),
            purgedUuids = purged,
            elapsedMs = 10_000L,
            epochMs = 1_760_000_000_000L,
        ).also { holder = it }
    }

    @Test
    fun pinSetupChangeLockoutIsolationAndInactivityTimeout() = runBlocking {
        val d = newDevice()
        d.mainLock.createInitialPin("123456".toCharArray())
        d.mainLock.finishOnboardingRestore()

        // Vault PIN cannot match main PIN.
        assertEquals(
            VaultPinSetupResult.MatchesMainPin,
            d.vault.setupVaultPin("123456".toCharArray()) { d.mainLock.verifyCurrentPin(it) },
        )
        assertFalse(d.vault.hasVaultPin())

        assertEquals(
            VaultPinSetupResult.Success,
            d.vault.setupVaultPin("654321".toCharArray()) { d.mainLock.verifyCurrentPin(it) },
        )
        assertTrue(d.vault.hasVaultPin())
        assertTrue(d.vault.state.value is VaultState.Unlocked)
        assertTrue(d.vaultFile.exists())

        // Inactivity timeout: 119,999 ms stays unlocked; recordInteraction resets; 120,000 ms locks.
        d.elapsedMs += PrivateVaultManager.AUTO_LOCK_TIMEOUT_MS - 1L
        assertFalse(d.vault.checkInactivityTimeout())
        d.vault.recordInteraction()
        d.elapsedMs += PrivateVaultManager.AUTO_LOCK_TIMEOUT_MS - 1L
        assertFalse(d.vault.checkInactivityTimeout())
        d.elapsedMs += 1L
        assertTrue(d.vault.checkInactivityTimeout())
        assertTrue(d.vault.state.value is VaultState.Locked)

        // 5 wrong vault PIN attempts trigger vault lockout without locking out the main PIN.
        repeat(4) { attempt ->
            val res = d.vault.unlock("000000".toCharArray())
            assertTrue(res is PinCheckResult.Wrong)
            assertEquals(attempt + 1, (res as PinCheckResult.Wrong).failedAttempts)
            assertEquals(0L, res.lockoutRemainingMs)
        }
        val fifth = d.vault.unlock("000000".toCharArray()) as PinCheckResult.Wrong
        assertEquals(5, fifth.failedAttempts)
        assertTrue(fifth.lockoutRemainingMs > 0L)
        assertTrue(d.vault.unlock("654321".toCharArray()) is PinCheckResult.LockedOut)

        // Main PIN remains completely unaffected.
        assertEquals(PinCheckResult.Success, d.mainLock.verifyPinForSensitiveAction("123456".toCharArray()))

        // Advance past 30s lockout and unlock vault.
        d.elapsedMs += fifth.lockoutRemainingMs + 100L
        d.epochMs += fifth.lockoutRemainingMs + 100L
        assertEquals(PinCheckResult.Success, d.vault.unlock("654321".toCharArray()))
        assertTrue(d.vault.state.value is VaultState.Unlocked)

        // Change vault PIN validations.
        assertTrue(
            d.vault.changeVaultPin("999999".toCharArray(), "111222".toCharArray()) {
                d.mainLock.verifyCurrentPin(it)
            } is VaultChangePinResult.WrongCurrent,
        )
        assertEquals(
            VaultChangePinResult.MatchesCurrent,
            d.vault.changeVaultPin("654321".toCharArray(), "654321".toCharArray()) {
                d.mainLock.verifyCurrentPin(it)
            },
        )
        assertEquals(
            VaultChangePinResult.MatchesMainPin,
            d.vault.changeVaultPin("654321".toCharArray(), "123456".toCharArray()) {
                d.mainLock.verifyCurrentPin(it)
            },
        )
        assertEquals(
            VaultChangePinResult.Success,
            d.vault.changeVaultPin("654321".toCharArray(), "246810".toCharArray()) {
                d.mainLock.verifyCurrentPin(it)
            },
        )
        d.vault.lock()
        assertEquals(PinCheckResult.Success, d.vault.unlock("246810".toCharArray()))
    }

    @Test
    fun hiddenEntriesAreIsolatedAcrossAllPublicQueriesAndWipedCleanly() = runBlocking {
        val d = newDevice()
        d.vault.setupVaultPin("654321".toCharArray()) { false }

        val visibleId = d.repo.createEntry(
            title = "Public morning",
            body = "Sunny walk today.",
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 12, 17),
            tags = listOf("Daily", "Shared"),
        )
        val hiddenId = d.repo.createEntry(
            title = "Secret note",
            body = "Contains xyzzyhiddenword token.",
            mood = Mood.ROUGH,
            entryDate = CalendarDate(2025, 12, 17),
            tags = listOf("PrivateOnly", "Shared"),
        )
        // Pin first, then move into vault; pin must be cleared.
        assertEquals(PinToggleResult.Pinned, d.repo.togglePin(hiddenId))
        assertTrue(d.repo.setEntryHidden(hiddenId, true))
        val reloadedHidden = d.repo.getEntry(hiddenId)!!
        assertTrue(reloadedHidden.hidden)
        assertNull(reloadedHidden.pinnedAt)
        assertEquals(PinToggleResult.NotFound, d.repo.togglePin(hiddenId))
        assertFalse(d.repo.setPinnedAt(hiddenId, 123L))

        // Add attachments: visible, hidden entry, new-vault draft (-1L), and hidden edit draft.
        val visUuid = UUID.randomUUID().toString()
        val visBytes = ByteArray(1_000) { 1 }
        d.db.attachmentDao().insert(
            AttachmentEntity(
                uuid = visUuid,
                entryId = visibleId,
                type = "photo",
                mimeType = "image/jpeg",
                byteSize = visBytes.size.toLong(),
                sha256 = d.mediaStore.writeMediaBytes(visUuid, visBytes),
                createdAt = d.epochMs,
            ),
        )
        val hidUuid = UUID.randomUUID().toString()
        val hidBytes = ByteArray(2_500) { 2 }
        d.db.attachmentDao().insert(
            AttachmentEntity(
                uuid = hidUuid,
                entryId = hiddenId,
                type = "photo",
                mimeType = "image/jpeg",
                byteSize = hidBytes.size.toLong(),
                sha256 = d.mediaStore.writeMediaBytes(hidUuid, hidBytes),
                createdAt = d.epochMs,
            ),
        )
        val draftVaultUuid = UUID.randomUUID().toString()
        val draftVaultBytes = ByteArray(700) { 3 }
        d.db.attachmentDao().insert(
            AttachmentEntity(
                uuid = draftVaultUuid,
                draftKey = Draft.NEW_VAULT_ENTRY_KEY,
                type = "photo",
                mimeType = "image/jpeg",
                byteSize = draftVaultBytes.size.toLong(),
                sha256 = d.mediaStore.writeMediaBytes(draftVaultUuid, draftVaultBytes),
                createdAt = d.epochMs,
            ),
        )
        val hiddenEditDraftUuid = UUID.randomUUID().toString()
        val hiddenEditDraftBytes = ByteArray(900) { 4 }
        d.db.attachmentDao().insert(
            AttachmentEntity(
                uuid = hiddenEditDraftUuid,
                draftKey = hiddenId,
                type = "photo",
                mimeType = "image/jpeg",
                byteSize = hiddenEditDraftBytes.size.toLong(),
                sha256 = d.mediaStore.writeMediaBytes(hiddenEditDraftUuid, hiddenEditDraftBytes),
                createdAt = d.epochMs,
            ),
        )

        d.repo.saveDraft(null, "Vault draft", "Unfinished", Mood.STEADY, CalendarDate(2026, 12, 17), emptyList(), isVaultNew = true)
        d.repo.saveDraft(hiddenId, "Editing secret", "More", Mood.ROUGH, CalendarDate(2025, 12, 17), emptyList())

        // Timeline, counts, pins.
        assertEquals(listOf(visibleId), d.repo.observeEntries().first().map { it.id })
        assertEquals(1, d.repo.countEntries())
        assertEquals(1, d.repo.observeEntryCount().first())
        assertEquals(0, d.repo.countEntriesForDate(CalendarDate(2025, 12, 17)))
        assertEquals(1, d.repo.countHiddenEntries())
        assertEquals(listOf(hiddenId), d.repo.observeHiddenEntries().first().map { it.id })
        assertTrue(d.repo.observePinnedEntries().first().isEmpty())

        // Calendar.
        assertTrue(d.repo.getMonthSummaries(JournalYearMonth(2025, 12)).isEmpty())
        assertTrue(d.repo.observeEntriesForDate(CalendarDate(2025, 12, 17)).first().isEmpty())

        // Search and FTS.
        assertTrue(d.repo.searchEntries("xyzzyhiddenword").isEmpty())
        val filteredPublic = d.repo.searchFiltered("xyzzyhiddenword")
        assertTrue(filteredPublic.items.isEmpty())
        assertEquals(0, filteredPublic.totalCount)
        val filteredVault = d.repo.searchFiltered("xyzzyhiddenword", visibility = EntryVisibilityFilter.HIDDEN_ONLY)
        assertEquals(listOf(hiddenId), filteredVault.items.map { it.id })

        // Tags & counts.
        assertEquals(listOf("Daily", "Shared"), d.repo.observeAllTagNames().first())
        val visibleTags = d.repo.observeTagsWithCounts().first().associate { it.name to it.entryCount }
        assertEquals(mapOf("Daily" to 1, "Shared" to 1), visibleTags)
        val allTags = d.repo.observeAllTagsWithCounts().first().associate { it.name to it.entryCount }
        assertEquals(mapOf("Daily" to 1, "PrivateOnly" to 1, "Shared" to 2), allTags)

        // Insights & On this day.
        val insightsData = d.insights.loadInsights(CalendarDate(2026, 12, 17), WeekStart.MONDAY)
        assertEquals(1, insightsData.allTimeCount)
        assertEquals(5L, insightsData.totalWords)
        assertEquals(0, insightsData.moodCounts[Mood.ROUGH])
        assertEquals(setOf("Daily", "Shared"), insightsData.topTags.map { it.name }.toSet())
        assertTrue(d.repo.getOnThisDay(CalendarDate(2026, 12, 17)).isEmpty())

        // Drafts & storage stats.
        assertNull(d.repo.observeLatestDraft().first())
        val stats = d.db.attachmentDao().observeStorageStats().first()
        assertEquals(1, stats.attachmentCount)
        assertEquals(1_000L, stats.totalBytes)

        // Move out restores visibility without re-pinning.
        assertTrue(d.repo.setEntryHidden(hiddenId, false))
        assertEquals(2, d.repo.countEntries())
        assertNull(d.repo.getEntry(hiddenId)!!.pinnedAt)

        // Move back in and wipe vault.
        assertTrue(d.repo.setEntryHidden(hiddenId, true))
        val deleted = d.repo.deleteAllHiddenEntries()
        d.vault.removeVaultPin()

        assertEquals(1, deleted)
        assertEquals(0, d.repo.countHiddenEntries())
        assertEquals(1, d.repo.countEntries())
        assertNull(d.repo.getDraft(null, isVaultNew = true))
        assertNull(d.repo.getDraft(hiddenId))
        assertTrue(d.purgedUuids.containsAll(listOf(hidUuid, draftVaultUuid, hiddenEditDraftUuid)))
        assertFalse(d.mediaStore.mediaFileExists(hidUuid))
        assertFalse(d.mediaStore.mediaFileExists(draftVaultUuid))
        assertFalse(d.mediaStore.mediaFileExists(hiddenEditDraftUuid))
        assertTrue(d.mediaStore.mediaFileExists(visUuid))
        assertEquals(1, d.db.entryDao().countFtsRows())
        assertFalse(d.vaultFile.exists())
        assertFalse(d.vault.hasVaultPin())
    }

    @Test
    fun backupV4_preservesHiddenFlagExcludesVaultPinAndKeepsRestoredHiddenUntilNewPin() = runBlocking {
        val source = newDevice()
        source.vault.setupVaultPin("654321".toCharArray()) { false }
        source.repo.createEntry("Visible", "Open text", Mood.GOOD, CalendarDate(2026, 12, 17), emptyList())
        val hiddenId = source.repo.createEntry("Hidden", "Vault text", Mood.LOW, CalendarDate(2026, 12, 16), emptyList(), hidden = true)
        val hiddenUuid = source.repo.getEntry(hiddenId)!!.uuid

        val backupFile = File(tempFolder.root, "v4_vault.journalbackup")
        val pass = "vault-backup-passphrase-123"
        val outcome = source.backup.exportToFile(backupFile, pass.toCharArray())
        assertEquals(2, outcome.entryCount)

        // Visible-only count is saved in lastBackupEntryCount so backup reminders never leak vault count.
        val sourceSettings = source.settings.settings.first()
        assertEquals(1, sourceSettings.lastBackupEntryCount)

        val rawDataJson = readZipEntryText(backupFile, pass, "data.json")
        assertTrue(rawDataJson.contains("\"hidden\":true"))
        assertFalse(rawDataJson.contains("vaultPin"))
        assertFalse(rawDataJson.contains("lockout"))
        assertFalse(rawDataJson.contains("654321"))

        val target = newDevice()
        val parsed = target.backup.inspectFile(backupFile, pass.toCharArray())
        assertEquals(5, parsed.manifest.formatVersion)
        target.backup.applyRestore(parsed, RestoreMode.REPLACE)

        assertEquals(1, target.repo.countEntries())
        assertEquals(1, target.repo.countHiddenEntries())
        assertEquals(listOf("Visible"), target.repo.observeEntries().first().map { it.title })
        assertNotNull(target.db.entryDao().findEntryByUuid(hiddenUuid))
        assertTrue(target.db.entryDao().findEntryByUuid(hiddenUuid)!!.hidden)
        assertFalse(target.vault.hasVaultPin())

        target.vault.refreshState(hasHiddenEntries = target.repo.countHiddenEntries() > 0)
        assertEquals(VaultState.NotConfigured(hasHiddenEntries = true), target.vault.state.value)
    }

    private fun readZipEntryText(file: File, pass: String, entryName: String): String {
        FileInputStream(file).use { raw ->
            fastBackupCrypto.openDecryptingStream(raw, pass.toCharArray()).use { gcm ->
                ZipInputStream(gcm).use { zis ->
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        if (entry.name == entryName) return zis.readBytes().toString(Charsets.UTF_8)
                        zis.closeEntry()
                    }
                }
            }
        }
        error("Entry $entryName not found")
    }
}
