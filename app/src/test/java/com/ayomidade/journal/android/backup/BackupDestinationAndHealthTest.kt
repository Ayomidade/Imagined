package com.ayomidade.journal.android.backup

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.AttachmentEntity
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.BackupDestinationRepository
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Mood
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class BackupDestinationAndHealthTest {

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

    private data class Env(
        val noBackupDir: File,
        val cacheDir: File,
        val stagingDir: File,
        val db: JournalDatabase,
        val settings: SettingsRepository,
        val mediaStore: MediaStore,
        val journalRepo: JournalRepository,
        val backupManager: BackupManager,
        val destRepo: BackupDestinationRepository,
        val destManager: BackupDestinationManager,
        val storage: InMemoryBackupDestinationStorage,
    )

    private fun newEnv(
        clock: () -> Long,
        storage: InMemoryBackupDestinationStorage = InMemoryBackupDestinationStorage(clock),
        onAfterCopyChunk: (suspend (Long) -> Unit)? = null,
    ): Env {
        val noBackup = tempFolder.newFolder("dh_nb_${System.nanoTime()}")
        val cache = tempFolder.newFolder("dh_c_${System.nanoTime()}")
        val wrapped = object : ContextWrapper(baseContext) {
            override fun getNoBackupFilesDir(): File = noBackup
            override fun getCacheDir(): File = cache
            override fun getApplicationContext(): Context = this
        }
        val db = JournalDatabase.buildInMemory(wrapped).also(databases::add)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also(scopes::add)
        val dsFile = File(tempFolder.root, "dh_settings_${UUID.randomUUID()}.preferences_pb")
        val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { dsFile })
        val wrapSecret = ByteArray(32).also(random::nextBytes)
        val keyManager = MediaKeyManager(
            context = wrapped,
            wrapKey = { plain, aad -> wrapAes(wrapSecret, plain, aad) },
            unwrapKey = { payload, aad -> unwrapAes(wrapSecret, payload, aad) },
        )
        val mediaStore = MediaStore(wrapped, keyManager, chunkSize = 4096) { 4L * 1024L * 1024L * 1024L }
        val bitmapCache = MediaBitmapCache(mediaStore)
        val attachmentRepo = AttachmentRepository(wrapped, db, mediaStore, bitmapCache, Dispatchers.Unconfined, clock)
        val journalRepo = JournalRepository(db, clockMillis = clock, ioDispatcher = Dispatchers.Unconfined)
        val snapshotStore = SafetySnapshotStore(
            snapshotFile = File(noBackup, "safety.bin"),
            wrapKey = SnapshotKeyWrapper { plain, aad -> wrapAes(wrapSecret, plain, aad) },
            unwrapKey = SnapshotKeyUnwrapper { payload, aad -> unwrapAes(wrapSecret, payload, aad) },
        )
        val backupManager = BackupManager(
            context = wrapped,
            database = db,
            settingsRepository = settings,
            crypto = fastCrypto,
            safetySnapshotStore = snapshotStore,
            mediaStore = mediaStore,
            attachmentRepository = attachmentRepo,
            mediaBitmapCache = bitmapCache,
            appVersion = "1.7-test",
            ioDispatcher = Dispatchers.Unconfined,
            clockMillis = clock,
        )
        val stagingDir = File(cache, MediaStore.DIR_BACKUP_STAGING)
        val destRepo = BackupDestinationRepository(db.backupDestinationDao(), settings)
        val destManager = BackupDestinationManager(
            context = wrapped,
            backupManager = backupManager,
            repository = destRepo,
            storage = storage,
            stagingDir = stagingDir,
            freeSpaceBytesProvider = { 4L * 1024L * 1024L * 1024L },
            clockMillis = clock,
            ioDispatcher = Dispatchers.Unconfined,
            onAfterCopyChunkForTest = onAfterCopyChunk,
        )
        return Env(noBackup, cache, stagingDir, db, settings, mediaStore, journalRepo, backupManager, destRepo, destManager, storage)
    }

    @Test
    fun folderRotation_keepsNewestNAndNeverTouchesUnrelatedFakeOrUnreadableFiles() = runBlocking {
        var now = 1_750_000_000_000L
        val env = newEnv(clock = { now })
        val pass = "folder-rotation-passphrase"
        env.journalRepo.createEntry("Day 1", "Body", Mood.GOOD, CalendarDate(2026, 12, 18), listOf("Life"))

        val treeUri = Uri.parse("content://local/tree/primary:JournalBackups")
        env.storage.permitted.add(treeUri)
        val added = env.destManager.addFolder(treeUri, "JournalBackups") as AddDestinationResult.Added
        assertEquals(5, added.destination.keepCount)

        // Seed an unrelated file, a spoofed matching filename with invalid header, and an unreadable matching file.
        val notesUri = env.storage.putFolderDoc(treeUri, "notes.txt", "text/plain", "keep me".toByteArray(), now - 90_000L)
        val fakeUri = env.storage.putFolderDoc(
            treeUri,
            "journal-backup-2020-01-01-000001.journalbackup",
            BackupManager.MIME_TYPE,
            "not a valid velora backup header".toByteArray(),
            now - 80_000L,
        )
        val unreadableUri = env.storage.putFolderDoc(
            treeUri,
            "journal-backup-2020-01-02-000001.journalbackup",
            BackupManager.MIME_TYPE,
            ByteArray(128),
            now - 70_000L,
        )
        env.storage.unreadableUris.add(unreadableUri)

        // Run 6 backups with default keepCount = 5.
        repeat(6) {
            now += 10_000L
            val res = env.destManager.backUpToAllEnabled(pass.toCharArray())
            assertEquals(1, res.verifiedCount)
        }
        var names = env.storage.listFolderChildren(treeUri).map { it.displayName }.toSet()
        assertTrue(notesUri in env.storage.files)
        assertTrue(fakeUri in env.storage.files)
        assertTrue(unreadableUri in env.storage.files)
        val validCount5 = names.count { it != "notes.txt" && it != "journal-backup-2020-01-01-000001.journalbackup" && it != "journal-backup-2020-01-02-000001.journalbackup" }
        assertEquals(5, validCount5)

        // Lower keepCount to 3 and run once more -> only 3 newest valid backups remain.
        env.destManager.setKeepCount(added.destination.id, 3)
        now += 10_000L
        val res7 = env.destManager.backUpToAllEnabled(pass.toCharArray())
        assertEquals(1, res7.verifiedCount)
        names = env.storage.listFolderChildren(treeUri).map { it.displayName }.toSet()
        assertTrue(notesUri in env.storage.files)
        assertTrue(fakeUri in env.storage.files)
        assertTrue(unreadableUri in env.storage.files)
        val validCount3 = names.count { it != "notes.txt" && it != "journal-backup-2020-01-01-000001.journalbackup" && it != "journal-backup-2020-01-02-000001.journalbackup" }
        assertEquals(3, validCount3)
    }

    @Test
    fun cloudOverwrite_handlesSuccessRejectedWtLostPermissionAndMidWriteRollback() = runBlocking {
        var now = 1_750_000_000_000L
        val env = newEnv(clock = { now })
        val pass = "cloud-overwrite-passphrase"
        env.journalRepo.createEntry("Note", "v1", Mood.GOOD, CalendarDate(2026, 12, 18), emptyList())

        val cloudUri = Uri.parse("content://cloud/doc/velora")
        env.storage.files[cloudUri] = ByteArray(0)
        env.storage.permitted.add(cloudUri)
        val added = env.destManager.linkCloudFile(cloudUri, "velora.journalbackup") as AddDestinationResult.Added

        // 1. Initial overwrite succeeds and is VERIFIED.
        val r1 = env.destManager.backUpToAllEnabled(pass.toCharArray())
        assertEquals(BackupDestinationStatus.VERIFIED, r1.outcomes.single().status)
        val goodCopy = env.storage.files[cloudUri]!!.copyOf()
        assertTrue(goodCopy.isNotEmpty())

        // 2. Rejected "wt" -> NEEDS_ATTENTION, previous copy untouched.
        now += 5_000L
        env.storage.rejectWtUris.add(cloudUri)
        val r2 = env.destManager.backUpToDestination(added.destination.id, pass.toCharArray())
        assertEquals(BackupDestinationStatus.NEEDS_ATTENTION, r2.outcomes.single().status)
        assertArrayEquals(goodCopy, env.storage.files[cloudUri])
        env.storage.rejectWtUris.remove(cloudUri)

        // 3. Lost permission -> NEEDS_ATTENTION, previous copy untouched.
        now += 5_000L
        env.storage.permitted.remove(cloudUri)
        val r3 = env.destManager.backUpToDestination(added.destination.id, pass.toCharArray())
        assertEquals(BackupDestinationStatus.NEEDS_ATTENTION, r3.outcomes.single().status)
        assertTrue(r3.outcomes.single().isPermissionLost)
        assertArrayEquals(goodCopy, env.storage.files[cloudUri])
        env.storage.permitted.add(cloudUri)

        // 4. Mid-write IOException after truncation -> rollback restores prior copy and marks NEEDS_ATTENTION.
        now += 5_000L
        env.journalRepo.createEntry("Note 2", "v2", Mood.GOOD, CalendarDate(2026, 12, 18), emptyList())
        env.storage.throwIoOnWriteOnce.add(cloudUri)
        val r4 = env.destManager.backUpToDestination(added.destination.id, pass.toCharArray())
        assertEquals(BackupDestinationStatus.NEEDS_ATTENTION, r4.outcomes.single().status)
        assertArrayEquals(goodCopy, env.storage.files[cloudUri])
        assertTrue(env.stagingDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun verificationStatuses_coverUnreadableVariantsAndCorruptMismatch() = runBlocking {
        var now = 1_750_000_000_000L
        val env = newEnv(clock = { now })
        val pass = "verify-status-passphrase"
        env.journalRepo.createEntry("Entry", "Hello", Mood.GOOD, CalendarDate(2026, 12, 18), emptyList())

        val treeUri = Uri.parse("content://local/tree/verify")
        env.storage.permitted.add(treeUri)
        val folder = env.destManager.addFolder(treeUri, "Verify") as AddDestinationResult.Added

        // Null stream -> SAVED_UNVERIFIED.
        env.storage.nextCreatedReadMode = ReadMode.RETURN_NULL
        assertEquals(
            BackupDestinationStatus.SAVED_UNVERIFIED,
            env.destManager.backUpToDestination(folder.destination.id, pass.toCharArray()).outcomes.single().status,
        )

        // SecurityException -> SAVED_UNVERIFIED.
        now += 10_000L
        env.storage.nextCreatedReadMode = ReadMode.THROW_SECURITY
        assertEquals(
            BackupDestinationStatus.SAVED_UNVERIFIED,
            env.destManager.backUpToDestination(folder.destination.id, pass.toCharArray()).outcomes.single().status,
        )

        // UnsupportedOperationException -> SAVED_UNVERIFIED.
        now += 10_000L
        env.storage.nextCreatedReadMode = ReadMode.THROW_UNSUPPORTED
        assertEquals(
            BackupDestinationStatus.SAVED_UNVERIFIED,
            env.destManager.backUpToDestination(folder.destination.id, pass.toCharArray()).outcomes.single().status,
        )

        // Corrupted read-back on folder -> FAILED and newly created file is deleted.
        val countBefore = env.storage.listFolderChildren(treeUri).size
        now += 10_000L
        env.storage.nextCreatedReadMode = ReadMode.CORRUPT
        assertEquals(
            BackupDestinationStatus.FAILED,
            env.destManager.backUpToDestination(folder.destination.id, pass.toCharArray()).outcomes.single().status,
        )
        assertEquals(countBefore, env.storage.listFolderChildren(treeUri).size)

        // Corrupted read-back on cloud -> FAILED and previous copy restored via rollback.
        val cloudUri = Uri.parse("content://cloud/doc/verify-cloud")
        env.storage.files[cloudUri] = ByteArray(0)
        env.storage.permitted.add(cloudUri)
        val cloud = env.destManager.linkCloudFile(cloudUri, "cloud.journalbackup") as AddDestinationResult.Added
        assertEquals(
            BackupDestinationStatus.VERIFIED,
            env.destManager.backUpToDestination(cloud.destination.id, pass.toCharArray()).outcomes.single().status,
        )
        val originalCloud = env.storage.files[cloudUri]!!.copyOf()
        now += 10_000L
        env.storage.corruptAfterWriteOnce.add(cloudUri)
        assertEquals(
            BackupDestinationStatus.FAILED,
            env.destManager.backUpToDestination(cloud.destination.id, pass.toCharArray()).outcomes.single().status,
        )
        assertArrayEquals(originalCloud, env.storage.files[cloudUri])
    }

    @Test
    fun cancellationDuringCopy_deletesPartialFolderFileAndStagingFile() = runBlocking {
        var now = 1_750_000_000_000L
        lateinit var cancelJob: Job
        var cancelledOnce = false
        val env = newEnv(
            clock = { now },
            onAfterCopyChunk = {
                if (!cancelledOnce) {
                    cancelledOnce = true
                    cancelJob.cancel()
                }
            },
        )
        val pass = "cancel-copy-passphrase"
        val entryId = env.journalRepo.createEntry("Big", "With media", Mood.GOOD, CalendarDate(2026, 12, 18), emptyList())
        val payload = ByteArray(90_000).also(random::nextBytes)
        val attUuid = UUID.randomUUID().toString()
        val sha = env.mediaStore.writeMediaBytes(attUuid, payload)
        env.db.attachmentDao().insert(
            AttachmentEntity(
                uuid = attUuid,
                entryId = entryId,
                type = "photo",
                mimeType = "image/jpeg",
                byteSize = payload.size.toLong(),
                width = 100,
                height = 100,
                sha256 = sha,
                createdAt = now,
            ),
        )

        val treeUri = Uri.parse("content://local/tree/cancel")
        env.storage.permitted.add(treeUri)
        val existingUri = env.storage.putFolderDoc(treeUri, "existing.txt", "text/plain", "safe".toByteArray(), now - 1000L)
        env.destManager.addFolder(treeUri, "Cancel")

        var caughtCancel = false
        cancelJob = launch {
            try {
                env.destManager.backUpToAllEnabled(pass.toCharArray())
            } catch (_: CancellationException) {
                caughtCancel = true
            }
        }
        cancelJob.join()
        assertTrue(caughtCancel)
        val remaining = env.storage.listFolderChildren(treeUri).map { it.uri }
        assertEquals(listOf(existingUri), remaining)
        assertTrue(env.stagingDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun healthEvaluatorAndReminderPolicy_enforceProtectionRules() {
        val now = 1_750_000_000_000L
        val recent = now - TimeUnit.DAYS.toMillis(2)
        val stale = now - TimeUnit.DAYS.toMillis(10)

        fun dest(
            id: Long,
            type: BackupDestinationType,
            status: BackupDestinationStatus,
            successAt: Long?,
            enabled: Boolean = true,
        ) = BackupDestination(
            id = id,
            type = type,
            label = "d$id",
            uri = "content://d/$id",
            lastAttemptAt = successAt,
            lastSuccessAt = successAt,
            lastStatus = status,
            lastSizeBytes = 100L,
            keepCount = 5,
            enabled = enabled,
        )

        // None -> NOT_PROTECTED.
        val none = BackupHealthEvaluator.evaluate(emptyList(), null, now)
        assertEquals(BackupHealthLevel.NOT_PROTECTED, none.level)
        assertFalse(BackupReminderPolicy.shouldShowForHealth(2, none, 0L, now))
        assertTrue(BackupReminderPolicy.shouldShowForHealth(3, none, 0L, now))
        assertFalse(BackupReminderPolicy.shouldShowForHealth(5, none, now + 1000L, now))

        // Only recent manual -> PARTLY_PROTECTED.
        val manualOnly = BackupHealthEvaluator.evaluate(emptyList(), recent, now)
        assertEquals(BackupHealthLevel.PARTLY_PROTECTED, manualOnly.level)
        assertFalse(manualOnly.hasFolderCopy)
        assertFalse(manualOnly.hasCloudCopy)

        // Only folder -> PARTLY_PROTECTED.
        val folderOnly = BackupHealthEvaluator.evaluate(
            listOf(dest(1, BackupDestinationType.LOCAL_FOLDER, BackupDestinationStatus.VERIFIED, recent)),
            null,
            now,
        )
        assertEquals(BackupHealthLevel.PARTLY_PROTECTED, folderOnly.level)
        assertTrue(folderOnly.hasFolderCopy)
        assertFalse(folderOnly.hasCloudCopy)

        // Only cloud (SAVED_UNVERIFIED still counts as success) -> PARTLY_PROTECTED.
        val cloudOnly = BackupHealthEvaluator.evaluate(
            listOf(dest(2, BackupDestinationType.CLOUD_FILE, BackupDestinationStatus.SAVED_UNVERIFIED, recent)),
            null,
            now,
        )
        assertEquals(BackupHealthLevel.PARTLY_PROTECTED, cloudOnly.level)
        assertTrue(cloudOnly.hasCloudCopy)

        // Both enabled and recent -> PROTECTED.
        val both = BackupHealthEvaluator.evaluate(
            listOf(
                dest(1, BackupDestinationType.LOCAL_FOLDER, BackupDestinationStatus.VERIFIED, recent),
                dest(2, BackupDestinationType.CLOUD_FILE, BackupDestinationStatus.VERIFIED, recent),
            ),
            null,
            now,
        )
        assertEquals(BackupHealthLevel.PROTECTED, both.level)
        assertFalse(BackupReminderPolicy.shouldShowForHealth(10, both, 0L, now))

        // Protected + extra destination needing attention -> reminder shows immediately.
        val bothWithAttention = BackupHealthEvaluator.evaluate(
            listOf(
                dest(1, BackupDestinationType.LOCAL_FOLDER, BackupDestinationStatus.VERIFIED, recent),
                dest(2, BackupDestinationType.CLOUD_FILE, BackupDestinationStatus.VERIFIED, recent),
                dest(3, BackupDestinationType.CLOUD_FILE, BackupDestinationStatus.NEEDS_ATTENTION, stale),
            ),
            null,
            now,
        )
        assertEquals(BackupHealthLevel.PROTECTED, bothWithAttention.level)
        assertTrue(bothWithAttention.hasAttentionNeeded)
        assertTrue(BackupReminderPolicy.shouldShowForHealth(1, bothWithAttention, 0L, now))

        // Disabled cloud ignored -> PARTLY_PROTECTED.
        val disabledCloud = BackupHealthEvaluator.evaluate(
            listOf(
                dest(1, BackupDestinationType.LOCAL_FOLDER, BackupDestinationStatus.VERIFIED, recent),
                dest(2, BackupDestinationType.CLOUD_FILE, BackupDestinationStatus.VERIFIED, recent, enabled = false),
            ),
            null,
            now,
        )
        assertEquals(BackupHealthLevel.PARTLY_PROTECTED, disabledCloud.level)

        // Older than 7 days -> NOT_PROTECTED, and reminder shows even with < 3 entries because a prior backup went stale.
        val old = BackupHealthEvaluator.evaluate(
            listOf(
                dest(1, BackupDestinationType.LOCAL_FOLDER, BackupDestinationStatus.VERIFIED, stale),
                dest(2, BackupDestinationType.CLOUD_FILE, BackupDestinationStatus.VERIFIED, stale),
            ),
            stale,
            now,
        )
        assertEquals(BackupHealthLevel.NOT_PROTECTED, old.level)
        assertTrue(BackupReminderPolicy.shouldShowForHealth(1, old, 0L, now))
    }

    @Test
    fun dryRunVerify_returnsExactCountsRejectsBadInputAndLeavesStateUnchanged() = runBlocking {
        val now = 1_750_000_000_000L
        val env = newEnv(clock = { now })
        val pass = "dry-run-strong-passphrase"
        val e1 = env.journalRepo.createEntry("First", "A", Mood.GOOD, CalendarDate(2026, 12, 10), listOf("Work"))
        env.journalRepo.createEntry("Second", "B", Mood.GOOD, CalendarDate(2026, 12, 18), listOf("Work", "Home"))
        val mediaBytes = "fake-jpeg-payload".toByteArray()
        val attUuid = UUID.randomUUID().toString()
        val sha = env.mediaStore.writeMediaBytes(attUuid, mediaBytes)
        env.db.attachmentDao().insert(
            AttachmentEntity(
                uuid = attUuid,
                entryId = e1,
                type = "photo",
                mimeType = "image/jpeg",
                byteSize = mediaBytes.size.toLong(),
                width = 10,
                height = 10,
                sha256 = sha,
                createdAt = now,
            ),
        )

        val backupFile = File(tempFolder.root, "dry.journalbackup")
        val exported = env.backupManager.exportToFile(backupFile, pass.toCharArray())

        // Run dry run on a separate clean device and verify zero side effects.
        val clean = newEnv(clock = { now + 50_000L })
        val cleanSettingsBefore = clean.settings.settings.first()
        val cleanFilesBefore = snapshotTree(clean.noBackupDir) + snapshotTree(clean.cacheDir)

        val dry = clean.backupManager.dryRunVerifyFile(backupFile, pass.toCharArray())
        assertEquals(2, dry.entryCount)
        assertEquals(2, dry.tagCount)
        assertEquals(1, dry.attachmentCount)
        assertEquals(mediaBytes.size.toLong(), dry.totalAttachmentBytes)
        assertEquals(CalendarDate(2026, 12, 10), dry.earliestDate)
        assertEquals(CalendarDate(2026, 12, 18), dry.latestDate)
        assertEquals(exported.createdAt, dry.createdAt)

        assertEquals(0, clean.journalRepo.countEntries())
        assertEquals(cleanSettingsBefore, clean.settings.settings.first())
        assertEquals(cleanFilesBefore, snapshotTree(clean.noBackupDir) + snapshotTree(clean.cacheDir))

        // Wrong passphrase -> WrongPassphrase.
        try {
            clean.backupManager.dryRunVerifyFile(backupFile, "wrong-passphrase-value".toCharArray())
            fail("Expected WrongPassphrase")
        } catch (_: BackupException.WrongPassphrase) {
            // Expected.
        }

        // Corrupt byte -> CorruptFile (or WrongPassphrase if first chunk tag flipped).
        val corruptFile = File(tempFolder.root, "dry_corrupt.journalbackup")
        val bytes = backupFile.readBytes().also {
            it[it.lastIndex - 2] = (it[it.lastIndex - 2].toInt() xor 0x5A).toByte()
        }
        corruptFile.writeBytes(bytes)
        try {
            clean.backupManager.dryRunVerifyFile(corruptFile, pass.toCharArray())
            fail("Expected BackupException on corrupt file")
        } catch (e: BackupException) {
            assertTrue(e is BackupException.CorruptFile || e is BackupException.WrongPassphrase)
        }
    }

    @Test
    fun backupDestinations_excludedFromArchiveAndPreservedAcrossReplaceRestore() = runBlocking {
        val now = 1_750_000_000_000L
        val env = newEnv(clock = { now })
        val pass = "exclude-dest-passphrase"
        env.journalRepo.createEntry("Original", "Text", Mood.GOOD, CalendarDate(2026, 12, 18), emptyList())
        env.destRepo.insert(BackupDestinationType.LOCAL_FOLDER, "PhoneFolder", "content://local/tree/phone")

        val backupFile = File(tempFolder.root, "no_dest.journalbackup")
        env.backupManager.exportToFile(backupFile, pass.toCharArray())

        val allJson = StringBuilder()
        backupFile.inputStream().use { raw ->
            fastCrypto.openDecryptingStream(raw, pass.toCharArray()).use { dec ->
                ZipInputStream(dec).use { zis ->
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        if (entry.name.endsWith(".json")) {
                            allJson.append(zis.readBytes().toString(Charsets.UTF_8))
                        }
                        zis.closeEntry()
                    }
                }
            }
        }
        assertFalse(allJson.toString().contains("content://local/tree/phone"))
        assertFalse(allJson.toString().contains("backup_destinations"))

        // Target device has its own destination; Replace restore must preserve it.
        val target = newEnv(clock = { now + 10_000L })
        target.journalRepo.createEntry("ToBeReplaced", "Old", Mood.LOW, CalendarDate(2026, 12, 1), emptyList())
        val kept = target.destRepo.insert(BackupDestinationType.CLOUD_FILE, "MyDrive", "content://cloud/doc/mine")

        val parsed = target.backupManager.inspectFile(backupFile, pass.toCharArray())
        target.backupManager.applyRestore(parsed, RestoreMode.REPLACE)

        val remaining = target.destRepo.getAllOnce()
        assertEquals(1, remaining.size)
        assertEquals(kept.uri, remaining.single().uri)
        assertEquals("MyDrive", remaining.single().label)
        assertNotNull(target.destRepo.getById(kept.id))
    }

    private fun snapshotTree(root: File): Map<String, Long> {
        if (!root.exists()) return emptyMap()
        return root.walkTopDown()
            .filter { it.isFile }
            .associate { it.relativeTo(root).path to it.length() }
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

    private enum class ReadMode {
        NORMAL,
        RETURN_NULL,
        THROW_SECURITY,
        THROW_UNSUPPORTED,
        CORRUPT,
    }

    private class InMemoryBackupDestinationStorage(
        private val clock: () -> Long,
    ) : BackupDestinationStorage {
        val permitted = mutableSetOf<Uri>()
        val files = linkedMapOf<Uri, ByteArray>()
        private val docs = linkedMapOf<Uri, StoredDocument>()
        private val folderChildren = linkedMapOf<Uri, MutableList<Uri>>()
        val rejectWtUris = mutableSetOf<Uri>()
        val throwIoOnWriteOnce = mutableSetOf<Uri>()
        val unreadableUris = mutableSetOf<Uri>()
        val securityUnreadableUris = mutableSetOf<Uri>()
        val unsupportedUnreadableUris = mutableSetOf<Uri>()
        val corruptReadBackUris = mutableSetOf<Uri>()
        val corruptAfterWriteOnce = mutableSetOf<Uri>()
        private val corruptReadOnce = mutableSetOf<Uri>()
        var nextCreatedReadMode: ReadMode = ReadMode.NORMAL
        private var seq = 0

        fun putFolderDoc(
            treeUri: Uri,
            displayName: String,
            mimeType: String,
            bytes: ByteArray,
            lastModified: Long,
        ): Uri {
            val uri = Uri.parse("$treeUri/doc/${++seq}/$displayName")
            files[uri] = bytes.copyOf()
            docs[uri] = StoredDocument(uri, displayName, mimeType, lastModified, bytes.size.toLong())
            folderChildren.getOrPut(treeUri) { mutableListOf() }.add(uri)
            return uri
        }

        override fun hasPersistedReadWritePermission(uri: Uri): Boolean = uri in permitted

        override fun takePersistablePermission(uri: Uri): Boolean {
            if (uri !in permitted) permitted.add(uri)
            return true
        }

        override fun releasePersistablePermission(uri: Uri) {
            permitted.remove(uri)
        }

        override fun resolveDisplayLabel(uri: Uri, type: BackupDestinationType): String =
            uri.lastPathSegment?.substringAfterLast(':') ?: "Destination"

        override fun listFolderChildren(treeUri: Uri): List<StoredDocument> =
            folderChildren[treeUri].orEmpty().mapNotNull { docs[it] }

        override fun createFolderFile(treeUri: Uri, mimeType: String, displayName: String): Uri {
            val uri = putFolderDoc(treeUri, displayName, mimeType, ByteArray(0), clock())
            when (nextCreatedReadMode) {
                ReadMode.NORMAL -> Unit
                ReadMode.RETURN_NULL -> unreadableUris.add(uri)
                ReadMode.THROW_SECURITY -> securityUnreadableUris.add(uri)
                ReadMode.THROW_UNSUPPORTED -> unsupportedUnreadableUris.add(uri)
                ReadMode.CORRUPT -> corruptReadBackUris.add(uri)
            }
            nextCreatedReadMode = ReadMode.NORMAL
            return uri
        }

        override fun openOutputStream(uri: Uri, mode: String): OutputStream {
            if (mode == "wt" && uri in rejectWtUris) {
                throw UnsupportedOperationException("Provider does not support overwrite")
            }
            if (mode.contains('t')) {
                files[uri] = ByteArray(0)
            }
            val shouldFailOnce = throwIoOnWriteOnce.remove(uri)
            val shouldCorruptOnce = corruptAfterWriteOnce.remove(uri)
            return object : ByteArrayOutputStream() {
                private var written = 0
                override fun write(b: ByteArray, off: Int, len: Int) {
                    super.write(b, off, len)
                    written += len
                    if (shouldFailOnce && written >= 32) {
                        files[uri] = toByteArray()
                        throw IOException("Simulated mid-write failure")
                    }
                }

                override fun close() {
                    super.close()
                    val data = toByteArray()
                    files[uri] = data
                    docs[uri]?.let { old ->
                        docs[uri] = old.copy(lastModified = clock(), sizeBytes = data.size.toLong())
                    }
                    if (shouldCorruptOnce) {
                        corruptReadOnce.add(uri)
                    }
                }
            }
        }

        override fun openInputStream(uri: Uri): InputStream? {
            if (uri in unreadableUris) return null
            if (uri in securityUnreadableUris) throw SecurityException("Read denied")
            if (uri in unsupportedUnreadableUris) throw UnsupportedOperationException("Read unsupported")
            val data = files[uri] ?: return null
            val out = data.copyOf()
            if ((uri in corruptReadBackUris || corruptReadOnce.remove(uri)) && out.isNotEmpty()) {
                out[0] = (out[0].toInt() xor 0xFF).toByte()
            }
            return ByteArrayInputStream(out)
        }

        override fun deleteDocument(uri: Uri): Boolean {
            val removed = files.remove(uri) != null
            docs.remove(uri)
            folderChildren.values.forEach { it.remove(uri) }
            return removed
        }
    }
}
