package com.ayomidade.journal.android.backup

import android.app.Notification
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.util.Log
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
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
import com.ayomidade.journal.android.model.UserSettings
import com.ayomidade.journal.android.reminders.ReminderContract
import com.ayomidade.journal.android.reminders.ReminderNotifications
import com.ayomidade.journal.android.security.BackupPassphraseStore
import com.ayomidade.journal.android.security.KeystoreCrypto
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
import org.junit.Assert.assertNotEquals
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class AutoBackupAndPassphraseTest {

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
        val config = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(baseContext, config)
    }

    @After
    fun tearDown() {
        databases.forEach { runCatching { it.close() } }
        scopes.forEach { it.cancel() }
        databases.clear()
        scopes.clear()
    }

    private fun newSoftwareCrypto(): Pair<KeystoreCrypto, AtomicBoolean> {
        var keyBytes: ByteArray? = ByteArray(32).also(random::nextBytes)
        val deleted = AtomicBoolean(false)
        val crypto = object : KeystoreCrypto("test_alias") {
            private fun activeKey(): ByteArray =
                keyBytes ?: ByteArray(32).also(random::nextBytes).also { keyBytes = it }

            override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray {
                val iv = ByteArray(12).also(random::nextBytes)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(activeKey(), "AES"), GCMParameterSpec(128, iv))
                if (associatedData.isNotEmpty()) cipher.updateAAD(associatedData)
                val ct = cipher.doFinal(plaintext)
                return ByteBuffer.allocate(1 + iv.size + ct.size)
                    .put(iv.size.toByte())
                    .put(iv)
                    .put(ct)
                    .array()
            }

            override fun decrypt(payload: ByteArray, associatedData: ByteArray): ByteArray {
                val ivLen = payload[0].toInt() and 0xFF
                val iv = payload.copyOfRange(1, 1 + ivLen)
                val ct = payload.copyOfRange(1 + ivLen, payload.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(activeKey(), "AES"), GCMParameterSpec(128, iv))
                if (associatedData.isNotEmpty()) cipher.updateAAD(associatedData)
                return cipher.doFinal(ct)
            }
        }
        // Wrap deletion marker via companion lambda returned alongside.
        return crypto to deleted
    }

    private fun newEnv(
        storage: BackupDestinationStorage = SimpleCloudStorage(),
        freeSpaceProvider: (() -> Long)? = { 4L * 1024L * 1024L * 1024L },
        clock: () -> Long = { 1_750_000_000_000L },
    ): TestEnv {
        val noBackup = tempFolder.newFolder("ab_nb_${System.nanoTime()}")
        val cache = tempFolder.newFolder("ab_c_${System.nanoTime()}")
        val wrapped = object : ContextWrapper(baseContext) {
            override fun getNoBackupFilesDir(): File = noBackup
            override fun getCacheDir(): File = cache
            override fun getApplicationContext(): Context = this
        }
        val db = JournalDatabase.buildInMemory(wrapped).also(databases::add)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also(scopes::add)
        val dsFile = File(tempFolder.root, "ab_settings_${UUID.randomUUID()}.preferences_pb")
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
        val destRepo = BackupDestinationRepository(db.backupDestinationDao(), settings)
        val destManager = BackupDestinationManager(
            context = wrapped,
            backupManager = backupManager,
            repository = destRepo,
            storage = storage,
            stagingDir = File(cache, MediaStore.DIR_BACKUP_STAGING),
            freeSpaceBytesProvider = freeSpaceProvider,
            clockMillis = clock,
            ioDispatcher = Dispatchers.Unconfined,
        )
        val keyDeleted = AtomicBoolean(false)
        val (crypto, _) = newSoftwareCrypto()
        val storeFile = File(noBackup, BackupPassphraseStore.FILE_NAME)
        val passphraseStore = BackupPassphraseStore(
            storageFile = storeFile,
            crypto = crypto,
            deleteKeystoreKey = { keyDeleted.set(true) },
        )
        return TestEnv(wrapped, noBackup, storeFile, keyDeleted, db, settings, journalRepo, backupManager, destRepo, destManager, passphraseStore)
    }

    private data class TestEnv(
        val context: Context,
        val noBackupDir: File,
        val passphraseFile: File,
        val keyDeleted: AtomicBoolean,
        val db: JournalDatabase,
        val settings: SettingsRepository,
        val journalRepo: JournalRepository,
        val backupManager: BackupManager,
        val destRepo: BackupDestinationRepository,
        val destManager: BackupDestinationManager,
        val passphraseStore: BackupPassphraseStore,
    )

    @Test
    fun passphraseStore_encryptsWithDistinctIvInNoBackupDirAndClearsCleanly() = runBlocking {
        val env = newEnv()
        val secret = "correct-horse-battery-staple-99"
        assertFalse(env.passphraseStore.hasPassphrase())
        assertFalse(env.passphraseStore.hasSavedPassphrase.value)
        assertNull(env.passphraseStore.loadPassphrase())

        val input1 = secret.toCharArray()
        env.passphraseStore.savePassphrase(input1)
        // Caller array is zeroed after save.
        assertTrue(input1.all { it == '\u0000' })
        assertTrue(env.passphraseFile.isFile)
        assertEquals(env.noBackupDir, env.passphraseFile.parentFile)
        assertTrue(env.passphraseStore.hasPassphrase())
        assertTrue(env.passphraseStore.hasSavedPassphrase.value)

        val cipher1 = env.passphraseFile.readBytes()
        assertFalse(cipher1.toString(Charsets.ISO_8859_1).contains(secret))

        val loaded = env.passphraseStore.loadPassphrase()
        assertNotNull(loaded)
        assertArrayEquals(secret.toCharArray(), loaded)

        // Saving the same passphrase again yields distinct IV and ciphertext.
        env.passphraseStore.savePassphrase(secret.toCharArray())
        val cipher2 = env.passphraseFile.readBytes()
        assertFalse(cipher1.contentEquals(cipher2))

        // Exported backup archive does not include the remembered passphrase anywhere.
        val exportFile = File(tempFolder.root, "check_no_pass.journalbackup")
        env.backupManager.exportToFile(exportFile, "different-export-passphrase".toCharArray())
        val rawBackup = exportFile.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(rawBackup.contains(secret))
        assertFalse(rawBackup.contains(BackupPassphraseStore.FILE_NAME))
        val plainZipText = readAllZipText(exportFile, "different-export-passphrase".toCharArray())
        assertFalse(plainZipText.contains(secret))
        assertFalse(plainZipText.contains(BackupPassphraseStore.FILE_NAME))

        // Corrupt file returns null gracefully.
        val corrupted = cipher2.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
        env.passphraseFile.writeBytes(corrupted)
        assertNull(env.passphraseStore.loadPassphrase())

        // Clearing removes file and drops Keystore key.
        env.passphraseStore.clearPassphrase()
        assertFalse(env.passphraseFile.exists())
        assertTrue(env.keyDeleted.get())
        assertFalse(env.passphraseStore.hasPassphrase())
        assertFalse(env.passphraseStore.hasSavedPassphrase.value)
        assertNull(env.passphraseStore.loadPassphrase())
    }

    @Test
    fun scheduler_schedulesDailyWeeklyAfterEntriesChargingAndCancelsOnDisable() {
        val wm = WorkManager.getInstance(baseContext)
        val scheduler = AutomaticBackupScheduler(baseContext)

        // Daily, not charging.
        scheduler.sync(
            UserSettings(
                autoBackupEnabled = true,
                autoBackupFrequency = AutoBackupFrequency.DAILY,
                autoBackupRequiresCharging = false,
            ),
        )
        var periodic = wm.getWorkInfosForUniqueWork(AutomaticBackupScheduler.UNIQUE_PERIODIC_WORK).get()
        assertEquals(1, periodic.size)
        // Unconstrained periodic work may transition to RUNNING immediately under WorkManagerTestInitHelper.
        assertTrue(
            "Expected ENQUEUED or RUNNING, got ${periodic[0].state}",
            periodic[0].state == WorkInfo.State.ENQUEUED || periodic[0].state == WorkInfo.State.RUNNING,
        )
        assertEquals(NetworkType.NOT_REQUIRED, periodic[0].constraints.requiredNetworkType)
        assertFalse(periodic[0].constraints.requiresCharging())
        assertEquals(TimeUnit.DAYS.toMillis(1), periodic[0].periodicityInfo?.repeatIntervalMillis)

        // Weekly, requires charging.
        scheduler.sync(
            UserSettings(
                autoBackupEnabled = true,
                autoBackupFrequency = AutoBackupFrequency.WEEKLY,
                autoBackupRequiresCharging = true,
            ),
        )
        periodic = wm.getWorkInfosForUniqueWork(AutomaticBackupScheduler.UNIQUE_PERIODIC_WORK).get()
        assertEquals(1, periodic.size)
        assertEquals(WorkInfo.State.ENQUEUED, periodic[0].state)
        assertEquals(NetworkType.NOT_REQUIRED, periodic[0].constraints.requiredNetworkType)
        assertTrue(periodic[0].constraints.requiresCharging())
        assertEquals(TimeUnit.DAYS.toMillis(7), periodic[0].periodicityInfo?.repeatIntervalMillis)

        // After N entries: below threshold -> not enqueued; at threshold -> enqueued.
        val afterSettings = UserSettings(
            autoBackupEnabled = true,
            autoBackupFrequency = AutoBackupFrequency.AFTER_ENTRIES,
            autoBackupEntryInterval = 4,
            autoBackupRequiresCharging = true,
            entriesSinceLastAutoBackup = 3,
        )
        scheduler.sync(afterSettings)
        periodic = wm.getWorkInfosForUniqueWork(AutomaticBackupScheduler.UNIQUE_PERIODIC_WORK).get()
        assertTrue(periodic.isEmpty() || periodic.all { it.state == WorkInfo.State.CANCELLED })
        var oneTime = wm.getWorkInfosForUniqueWork(AutomaticBackupScheduler.UNIQUE_ENTRIES_WORK).get()
        assertTrue(oneTime.isEmpty() || oneTime.all { it.state != WorkInfo.State.ENQUEUED })

        scheduler.onNewEntryCreatedIfDue(afterSettings, 4)
        oneTime = wm.getWorkInfosForUniqueWork(AutomaticBackupScheduler.UNIQUE_ENTRIES_WORK).get()
        assertEquals(1, oneTime.size)
        assertEquals(WorkInfo.State.ENQUEUED, oneTime[0].state)
        assertEquals(NetworkType.NOT_REQUIRED, oneTime[0].constraints.requiredNetworkType)
        assertTrue(oneTime[0].constraints.requiresCharging())

        // Disabled -> cancels both.
        scheduler.sync(afterSettings.copy(autoBackupEnabled = false))
        periodic = wm.getWorkInfosForUniqueWork(AutomaticBackupScheduler.UNIQUE_PERIODIC_WORK).get()
        oneTime = wm.getWorkInfosForUniqueWork(AutomaticBackupScheduler.UNIQUE_ENTRIES_WORK).get()
        assertTrue(periodic.all { it.state == WorkInfo.State.CANCELLED })
        assertTrue(oneTime.all { it.state == WorkInfo.State.CANCELLED })
    }

    @Test
    fun worker_disabledAndReminderOnlyModes() = runBlocking {
        val env = newEnv()
        var reminders = 0
        var finished = 0

        // Disabled -> success, no reminder, does not touch DB providers.
        var dbProviderCalls = 0
        val r0 = AutomaticBackupWorker.execute(
            settingsRepository = env.settings,
            passphraseStore = env.passphraseStore,
            destinationRepositoryProvider = { dbProviderCalls++; env.destRepo },
            destinationManagerProvider = { dbProviderCalls++; env.destManager },
            runAttemptCount = 0,
            todayIsoProvider = { "2026-12-18" },
            postReminder = { reminders++; true },
            postNeedsAttention = { false },
            postFailed = { false },
            onFinished = { finished++ },
        )
        assertEquals(ListenableWorker.Result.success(), r0)
        assertEquals(0, reminders)
        assertEquals(0, dbProviderCalls)
        assertEquals(1, finished)

        // Enabled without remembered passphrase -> reminder-only once per day, resets entry counter, never opens DB.
        env.settings.setAutoBackupEnabled(true)
        env.settings.setAutoBackupFrequency(AutoBackupFrequency.AFTER_ENTRIES)
        env.settings.incrementEntriesSinceLastAutoBackup()
        env.settings.incrementEntriesSinceLastAutoBackup()

        val r1 = AutomaticBackupWorker.execute(
            settingsRepository = env.settings,
            passphraseStore = env.passphraseStore,
            destinationRepositoryProvider = { dbProviderCalls++; env.destRepo },
            destinationManagerProvider = { dbProviderCalls++; env.destManager },
            runAttemptCount = 0,
            todayIsoProvider = { "2026-12-18" },
            postReminder = { reminders++; true },
            postNeedsAttention = { false },
            postFailed = { false },
            onFinished = { finished++ },
        )
        assertEquals(ListenableWorker.Result.success(), r1)
        assertEquals(1, reminders)
        assertEquals(0, dbProviderCalls)
        assertEquals(0, env.settings.settings.first().entriesSinceLastAutoBackup)

        // Same day again -> does not spam reminder.
        val r2 = AutomaticBackupWorker.execute(
            settingsRepository = env.settings,
            passphraseStore = env.passphraseStore,
            destinationRepositoryProvider = { dbProviderCalls++; env.destRepo },
            destinationManagerProvider = { dbProviderCalls++; env.destManager },
            runAttemptCount = 0,
            todayIsoProvider = { "2026-12-18" },
            postReminder = { reminders++; true },
            postNeedsAttention = { false },
            postFailed = { false },
            onFinished = { finished++ },
        )
        assertEquals(ListenableWorker.Result.success(), r2)
        assertEquals(1, reminders)
        assertEquals(0, dbProviderCalls)
        assertEquals(3, finished)
    }

    @Test
    fun worker_backsUpIncludingHiddenVaultEntryWithRememberedPassphrase() = runBlocking {
        val storage = SimpleCloudStorage()
        val env = newEnv(storage = storage)
        val pass = "auto-backup-strong-passphrase"
        env.passphraseStore.savePassphrase(pass.toCharArray())
        env.settings.setAutoBackupEnabled(true)
        env.journalRepo.createEntry("Public", "Hello", Mood.GOOD, CalendarDate(2026, 12, 18), emptyList(), hidden = false)
        env.journalRepo.createEntry("Hidden", "Vault secret text", Mood.LOW, CalendarDate(2026, 12, 18), emptyList(), hidden = true)

        val cloudUri = Uri.parse("content://cloud/doc/vault-test")
        storage.files[cloudUri] = ByteArray(0)
        storage.permitted.add(cloudUri)
        env.destManager.linkCloudFile(cloudUri, "velora.journalbackup")

        var finished = 0
        var failed = 0
        var attention = 0
        val res = AutomaticBackupWorker.execute(
            settingsRepository = env.settings,
            passphraseStore = env.passphraseStore,
            destinationRepositoryProvider = { env.destRepo },
            destinationManagerProvider = { env.destManager },
            runAttemptCount = 0,
            todayIsoProvider = { "2026-12-18" },
            postReminder = { false },
            postNeedsAttention = { attention++; true },
            postFailed = { failed++; true },
            onFinished = { finished++ },
        )
        assertEquals(ListenableWorker.Result.success(), res)
        assertEquals(1, finished)
        assertEquals(0, failed)
        assertEquals(0, attention)

        val savedBytes = storage.files[cloudUri]!!
        assertTrue(savedBytes.isNotEmpty())
        val tmp = File(tempFolder.root, "auto_out.journalbackup").apply { writeBytes(savedBytes) }
        val dry = env.backupManager.dryRunVerifyFile(tmp, pass.toCharArray())
        assertEquals(2, dry.entryCount)
        assertTrue(readAllZipText(tmp, pass.toCharArray()).contains("Vault secret text"))
    }

    @Test
    fun worker_retriesTransientFailuresThenFailsAndHandlesPermissionAndSpace() = runBlocking {
        // 1. Transient folder failure -> retry while attempt < 2, fail + notify at attempt 2.
        val folderStorage = SimpleCloudStorage().apply { failCreateFolder = true }
        val env1 = newEnv(storage = folderStorage)
        env1.passphraseStore.savePassphrase("valid-passphrase-123".toCharArray())
        env1.settings.setAutoBackupEnabled(true)
        val treeUri = Uri.parse("content://local/tree/backups")
        folderStorage.permitted.add(treeUri)
        env1.destManager.addFolder(treeUri, "Backups")

        var failed = 0
        assertEquals(
            ListenableWorker.Result.retry(),
            AutomaticBackupWorker.execute(
                env1.settings, env1.passphraseStore, { env1.destRepo }, { env1.destManager },
                runAttemptCount = 0, todayIsoProvider = { "2026-12-18" },
                postReminder = { false }, postNeedsAttention = { false }, postFailed = { failed++; true },
            ),
        )
        assertEquals(0, failed)

        assertEquals(
            ListenableWorker.Result.retry(),
            AutomaticBackupWorker.execute(
                env1.settings, env1.passphraseStore, { env1.destRepo }, { env1.destManager },
                runAttemptCount = 1, todayIsoProvider = { "2026-12-18" },
                postReminder = { false }, postNeedsAttention = { false }, postFailed = { failed++; true },
            ),
        )
        assertEquals(0, failed)

        assertEquals(
            ListenableWorker.Result.failure(),
            AutomaticBackupWorker.execute(
                env1.settings, env1.passphraseStore, { env1.destRepo }, { env1.destManager },
                runAttemptCount = 2, todayIsoProvider = { "2026-12-18" },
                postReminder = { false }, postNeedsAttention = { false }, postFailed = { failed++; true },
            ),
        )
        assertEquals(1, failed)

        // 2. Lost permission -> posts needs-attention notification.
        folderStorage.failCreateFolder = false
        folderStorage.permitted.clear()
        var attention = 0
        AutomaticBackupWorker.execute(
            env1.settings, env1.passphraseStore, { env1.destRepo }, { env1.destManager },
            runAttemptCount = 0, todayIsoProvider = { "2026-12-18" },
            postReminder = { false }, postNeedsAttention = { attention++; true }, postFailed = { failed++; true },
        )
        assertEquals(1, attention)

        // 3. Insufficient space -> posts failed and returns failure immediately (no retry).
        val env2 = newEnv(freeSpaceProvider = { 0L })
        env2.passphraseStore.savePassphrase("valid-passphrase-123".toCharArray())
        env2.settings.setAutoBackupEnabled(true)
        env2.destRepo.insert(BackupDestinationType.LOCAL_FOLDER, "Backups", treeUri.toString())
        var spaceFailed = 0
        val spaceRes = AutomaticBackupWorker.execute(
            env2.settings, env2.passphraseStore, { env2.destRepo }, { env2.destManager },
            runAttemptCount = 0, todayIsoProvider = { "2026-12-18" },
            postReminder = { false }, postNeedsAttention = { false }, postFailed = { spaceFailed++; true },
        )
        assertEquals(ListenableWorker.Result.failure(), spaceRes)
        assertEquals(1, spaceFailed)
    }

    @Test
    fun backupNotifications_areSecretGenericAndContainNoDigitsOrFilenames() {
        val notifications = listOf(
            ReminderNotifications.buildBackupReminderNotification(baseContext),
            ReminderNotifications.buildBackupFailedNotification(baseContext),
            ReminderNotifications.buildBackupNeedsAttentionNotification(baseContext),
        )
        for (notif in notifications) {
            assertEquals(ReminderContract.CHANNEL_BACKUP, notif.channelId)
            assertEquals(Notification.VISIBILITY_SECRET, notif.visibility)
            val title = notif.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val text = notif.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            assertTrue(title.isNotBlank())
            assertTrue(text.isNotBlank())
            val combined = "$title $text"
            assertFalse("Notification must not contain digits: $combined", combined.any { it.isDigit() })
            assertFalse("Notification must not contain file extension: $combined", combined.contains(".journalbackup"))
            assertNotEquals("", combined.trim())
        }
    }

    private fun readAllZipText(file: File, passphrase: CharArray): String {
        val sb = StringBuilder()
        file.inputStream().use { raw ->
            fastCrypto.openDecryptingStream(raw, passphrase).use { dec ->
                ZipInputStream(dec).use { zis ->
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        sb.append(entry.name).append('\n')
                        if (entry.name.endsWith(".json")) {
                            sb.append(zis.readBytes().toString(Charsets.UTF_8)).append('\n')
                        }
                        zis.closeEntry()
                    }
                }
            }
        }
        return sb.toString()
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

    private class SimpleCloudStorage : BackupDestinationStorage {
        val permitted = mutableSetOf<Uri>()
        val files = linkedMapOf<Uri, ByteArray>()
        var failCreateFolder = false

        override fun hasPersistedReadWritePermission(uri: Uri): Boolean = uri in permitted
        override fun takePersistablePermission(uri: Uri): Boolean {
            permitted.add(uri)
            return true
        }
        override fun releasePersistablePermission(uri: Uri) {
            permitted.remove(uri)
        }
        override fun resolveDisplayLabel(uri: Uri, type: BackupDestinationType): String = "TestDest"
        override fun listFolderChildren(treeUri: Uri): List<StoredDocument> = emptyList()
        override fun createFolderFile(treeUri: Uri, mimeType: String, displayName: String): Uri? {
            if (failCreateFolder) throw IOException("transient failure")
            val uri = Uri.parse("$treeUri/$displayName")
            files[uri] = ByteArray(0)
            return uri
        }
        override fun openOutputStream(uri: Uri, mode: String): OutputStream {
            if (mode.contains('t')) files[uri] = ByteArray(0)
            return object : ByteArrayOutputStream() {
                override fun close() {
                    super.close()
                    files[uri] = toByteArray()
                }
            }
        }
        override fun openInputStream(uri: Uri): InputStream? = files[uri]?.let { ByteArrayInputStream(it) }
        override fun deleteDocument(uri: Uri): Boolean = files.remove(uri) != null
    }
}
