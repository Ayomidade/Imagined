package com.ayomidade.journal.android.tags

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.backup.BackupCrypto
import com.ayomidade.journal.android.backup.BackupManager
import com.ayomidade.journal.android.backup.RestoreMode
import com.ayomidade.journal.android.backup.SafetySnapshotStore
import com.ayomidade.journal.android.backup.SnapshotKeyUnwrapper
import com.ayomidade.journal.android.backup.SnapshotKeyWrapper
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.TagRenameResult
import com.ayomidade.journal.android.model.TagSort
import com.ayomidade.journal.android.ui.tags.TagsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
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
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class TagManagementTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private val mainExecutor = Executors.newSingleThreadExecutor()
    private val mainDispatcher = mainExecutor.asCoroutineDispatcher()
    private val scopes = mutableListOf<CoroutineScope>()
    private val databases = mutableListOf<JournalDatabase>()
    private val testKey = ByteArray(32) { (it * 11 + 5).toByte() }
    private val fastCrypto = BackupCrypto(
        defaultIterations = 200,
        minIterations = 200,
        defaultChunkSize = 65_536,
    )

    private data class DeviceHarness(
        val database: JournalDatabase,
        val repository: JournalRepository,
        val settings: SettingsRepository,
        val manager: BackupManager,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        databases.forEach { runCatching { it.close() } }
        scopes.forEach { it.cancel() }
        databases.clear()
        scopes.clear()
        Dispatchers.resetMain()
        mainExecutor.shutdownNow()
    }

    private fun newDevice(clock: () -> Long): DeviceHarness {
        val db = JournalDatabase.buildInMemory(context).also(databases::add)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also(scopes::add)
        val dsFile = File(tempFolder.root, "settings_${UUID.randomUUID()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { dsFile }
        val settings = SettingsRepository(dataStore)
        val snapshotStore = SafetySnapshotStore(
            snapshotFile = File(tempFolder.root, "snapshot_${UUID.randomUUID()}.bin"),
            wrapKey = SnapshotKeyWrapper { plain, aad -> wrapInMemory(plain, aad) },
            unwrapKey = SnapshotKeyUnwrapper { payload, aad -> unwrapInMemory(payload, aad) },
        )
        val repo = JournalRepository(db, clockMillis = clock, ioDispatcher = Dispatchers.Unconfined)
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
        return DeviceHarness(db, repo, settings, manager)
    }

    @Test
    fun tagsViewModel_countsAndSortsByNameAndCount() = runBlocking {
        var now = 1_000L
        val device = newDevice { now.also { now += 100L } }
        device.repository.createEntry("E1", "b", Mood.GOOD, CalendarDate(2026, 12, 1), listOf("Zebra", "Apple"))
        device.repository.createEntry("E2", "b", Mood.GOOD, CalendarDate(2026, 12, 2), listOf("Zebra", "Mango", "Apple"))
        device.repository.createEntry("E3", "b", Mood.GOOD, CalendarDate(2026, 12, 3), listOf("Zebra", "Mango"))
        // Counts: Zebra=3, Apple=2, Mango=2

        val vm = TagsViewModel(device.repository)
        val byName = withTimeout(5_000L) { vm.uiState.first { !it.isLoading && it.tags.size == 3 } }
        assertEquals(listOf("Apple", "Mango", "Zebra"), byName.tags.map { it.name })
        assertEquals(listOf(2, 2, 3), byName.tags.map { it.entryCount })

        vm.setSort(TagSort.COUNT)
        val byCount = withTimeout(5_000L) { vm.uiState.first { it.sort == TagSort.COUNT } }
        assertEquals(listOf("Zebra", "Apple", "Mango"), byCount.tags.map { it.name })
    }

    @Test
    fun renameTag_preservesUuidBumpsUpdatedAtResyncsFtsAndDetectsConflicts() = runBlocking {
        var clock = 1_000L
        val device = newDevice { clock }
        val repo = device.repository

        val e1 = repo.createEntry("Sprint plan", "Body", Mood.STEADY, CalendarDate(2026, 12, 1), listOf("work"))
        val e2 = repo.createEntry("Dinner", "Pasta", Mood.GOOD, CalendarDate(2026, 12, 2), listOf("home"))
        val workTag = repo.observeTagsWithCounts().first().first { it.normalizedName == "work" }
        val homeTag = repo.observeTagsWithCounts().first().first { it.normalizedName == "home" }

        // Invalid name and missing tag
        assertEquals(TagRenameResult.InvalidName, repo.renameTag(workTag.id, "   "))
        assertEquals(TagRenameResult.NotFound, repo.renameTag(99_999L, "New"))

        // Case-insensitive conflict with another tag
        val conflict = repo.renameTag(workTag.id, "HOME")
        assertTrue(conflict is TagRenameResult.Conflict)
        assertEquals(homeTag.id, (conflict as TagRenameResult.Conflict).existingTag.id)

        // Case-only rename on self succeeds
        clock = 2_000L
        assertEquals(TagRenameResult.Renamed, repo.renameTag(workTag.id, "Work"))
        assertEquals("Work", repo.observeTagsWithCounts().first().first { it.id == workTag.id }.name)

        // Full rename preserves UUID, bumps e1 updatedAt, leaves e2 untouched, updates FTS
        clock = 3_000L
        assertEquals(TagRenameResult.Renamed, repo.renameTag(workTag.id, "Office"))
        val renamed = repo.observeTagsWithCounts().first().first { it.id == workTag.id }
        assertEquals(workTag.uuid, renamed.uuid)
        assertEquals("Office", renamed.name)
        assertEquals("office", renamed.normalizedName)

        assertEquals(3_000L, repo.getEntry(e1)!!.updatedAt)
        assertEquals(1_000L, repo.getEntry(e2)!!.updatedAt)
        assertTrue(repo.searchFiltered("work").items.isEmpty())
        assertEquals(listOf(e1), repo.searchFiltered("office").items.map { it.id })
    }

    @Test
    fun mergeAndDeleteTag_deduplicateKeepEntriesBumpUpdatedAtAndResyncFts() = runBlocking {
        var clock = 1_000L
        val device = newDevice { clock }
        val repo = device.repository

        val both = repo.createEntry("Both", "Body", Mood.GOOD, CalendarDate(2026, 12, 1), listOf("Errands", "Chores"))
        val onlySource = repo.createEntry("Only source", "Body", Mood.STEADY, CalendarDate(2026, 12, 2), listOf("Errands"))
        val onlyTarget = repo.createEntry("Only target", "Body", Mood.BRIGHT, CalendarDate(2026, 12, 3), listOf("Chores"))

        val tags = repo.observeTagsWithCounts().first().associateBy { it.normalizedName }
        val errands = tags.getValue("errands")
        val chores = tags.getValue("chores")

        clock = 5_000L
        val mergedCount = repo.mergeTags(errands.id, chores.id)
        assertEquals(2, mergedCount)

        val afterMerge = repo.observeTagsWithCounts().first()
        assertEquals(1, afterMerge.size)
        assertEquals("Chores", afterMerge.first().name)
        assertEquals(3, afterMerge.first().entryCount)

        assertEquals(listOf("Chores"), repo.getEntry(both)!!.tags)
        assertEquals(listOf("Chores"), repo.getEntry(onlySource)!!.tags)
        assertEquals(5_000L, repo.getEntry(both)!!.updatedAt)
        assertEquals(5_000L, repo.getEntry(onlySource)!!.updatedAt)
        assertEquals(1_000L, repo.getEntry(onlyTarget)!!.updatedAt)
        assertTrue(repo.searchFiltered("errands").items.isEmpty())
        assertEquals(3, repo.searchFiltered("chores").items.size)

        // Delete removes tag from all 3 entries without deleting any entry.
        clock = 9_000L
        val deletedCount = repo.deleteTag(chores.id)
        assertEquals(3, deletedCount)
        assertTrue(repo.observeTagsWithCounts().first().isEmpty())
        assertEquals(3, repo.observeEntries().first().size)
        assertTrue(repo.getEntry(both)!!.tags.isEmpty())
        assertEquals(9_000L, repo.getEntry(onlyTarget)!!.updatedAt)
        assertTrue(repo.searchFiltered("chores").items.isEmpty())
    }

    @Test
    fun backupAndRestore_mergeAndReplaceAfterRenameMergeAndDelete() = runBlocking {
        var clockA = 1_000L
        val deviceA = newDevice { clockA }
        val eWork = deviceA.repository.createEntry("Project", "Notes", Mood.GOOD, CalendarDate(2026, 12, 1), listOf("work"))
        val eTemp = deviceA.repository.createEntry("Drafty", "Keep entry", Mood.STEADY, CalendarDate(2026, 12, 2), listOf("temp"))
        val eErrand = deviceA.repository.createEntry("Groceries", "Milk", Mood.LOW, CalendarDate(2026, 12, 3), listOf("errands"))
        val eChore = deviceA.repository.createEntry("Laundry", "Fold", Mood.STEADY, CalendarDate(2026, 12, 4), listOf("chores"))

        val workUuid = deviceA.repository.getEntry(eWork)!!.uuid
        val tempUuid = deviceA.repository.getEntry(eTemp)!!.uuid
        val errandUuid = deviceA.repository.getEntry(eErrand)!!.uuid
        val choreUuid = deviceA.repository.getEntry(eChore)!!.uuid
        val pass = "passphrase-for-tags-test".toCharArray()

        // Seed deviceB from the initial backup so UUIDs match across devices.
        val initialBackup = tempFolder.newFile("initial.journalbackup")
        deviceA.manager.exportToFile(initialBackup, pass.copyOf())
        val deviceB = newDevice { 1_000L }
        val initialParsed = deviceB.manager.inspectFile(initialBackup, pass.copyOf())
        deviceB.manager.applyRestore(initialParsed, RestoreMode.REPLACE, applyTheme = false)

        // Apply rename, delete, and merge on deviceA at a strictly newer clock.
        val tagsA = deviceA.repository.observeTagsWithCounts().first().associateBy { it.normalizedName }
        clockA = 5_000L
        assertEquals(TagRenameResult.Renamed, deviceA.repository.renameTag(tagsA.getValue("work").id, "Office"))
        clockA = 6_000L
        assertEquals(1, deviceA.repository.deleteTag(tagsA.getValue("temp").id))
        clockA = 7_000L
        assertEquals(1, deviceA.repository.mergeTags(tagsA.getValue("errands").id, tagsA.getValue("chores").id))

        val updatedBackup = tempFolder.newFile("updated.journalbackup")
        deviceA.manager.exportToFile(updatedBackup, pass.copyOf())

        // Merge onto deviceB.
        val mergeParsed = deviceB.manager.inspectFile(updatedBackup, pass.copyOf())
        deviceB.manager.applyRestore(mergeParsed, RestoreMode.MERGE, applyTheme = false)

        val entriesB = deviceB.repository.observeEntries().first().associateBy { it.uuid }
        assertEquals(listOf("Office"), entriesB.getValue(workUuid).tags)
        assertTrue(entriesB.getValue(tempUuid).tags.isEmpty())
        assertEquals(listOf("chores"), entriesB.getValue(errandUuid).tags)
        assertEquals(listOf("chores"), entriesB.getValue(choreUuid).tags)

        val tagNamesB = deviceB.repository.observeTagsWithCounts().first().map { it.normalizedName }
        assertTrue(tagNamesB.contains("office"))
        assertTrue(!tagNamesB.contains("work"))
        assertEquals(1, deviceB.repository.searchFiltered("office").items.size)
        assertTrue(deviceB.repository.searchFiltered("work").items.isEmpty())
        assertTrue(deviceB.repository.searchFiltered("temp").items.isEmpty())
        assertEquals(2, deviceB.repository.searchFiltered("chores").items.size)

        // Replace onto deviceC (which initially had unrelated data).
        val deviceC = newDevice { 500L }
        deviceC.repository.createEntry("Old", "Gone", Mood.ROUGH, CalendarDate(2025, 1, 1), listOf("stale"))
        val replaceParsed = deviceC.manager.inspectFile(updatedBackup, pass.copyOf())
        deviceC.manager.applyRestore(replaceParsed, RestoreMode.REPLACE, applyTheme = false)

        val tagsC = deviceC.repository.observeTagsWithCounts().first().associateBy { it.normalizedName }
        assertEquals(setOf("office", "chores"), tagsC.keys)
        assertNotNull(deviceC.repository.observeEntries().first().firstOrNull { it.uuid == tempUuid })
        assertNull(tagsC["stale"])
        assertEquals(1, deviceC.repository.searchFiltered("office").items.size)
        assertEquals(2, deviceC.repository.searchFiltered("chores").items.size)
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
