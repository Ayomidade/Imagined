package com.ayomidade.journal.android.reminders

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Icon
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.backup.BackupCrypto
import com.ayomidade.journal.android.backup.BackupManager
import com.ayomidade.journal.android.backup.BackupSettings
import com.ayomidade.journal.android.backup.RestoreMode
import com.ayomidade.journal.android.backup.SafetySnapshotStore
import com.ayomidade.journal.android.backup.SnapshotKeyUnwrapper
import com.ayomidade.journal.android.backup.SnapshotKeyWrapper
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.EntryEntity
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class NotificationBrandingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var app: Application
    private lateinit var notificationManager: NotificationManager
    private val scopes = mutableListOf<CoroutineScope>()
    private val databases = mutableListOf<JournalDatabase>()
    private val fastCrypto = BackupCrypto(defaultIterations = 200, minIterations = 200, defaultChunkSize = 65_536)

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        notificationManager = app.getSystemService(NotificationManager::class.java)
        notificationManager.cancelAll()
        NotificationBranding.clearCache()
    }

    @After
    fun tearDown() {
        NotificationBranding.clearCache()
        databases.forEach { runCatching { it.close() } }
        scopes.forEach { it.cancel() }
        databases.clear()
        scopes.clear()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun helper_returnsSquareCircularBitmapOfExpectedSizeAndCachesInstance() {
        val standardFirst = NotificationBranding.getLargeIcon(app, isLiteMode = false)
        assertNotNull(standardFirst)
        assertEquals(NotificationBranding.STANDARD_SIZE_PX, standardFirst!!.width)
        assertEquals(NotificationBranding.STANDARD_SIZE_PX, standardFirst.height)
        // Corner outside the circle mask is transparent; center is opaque.
        assertEquals(0, Color.alpha(standardFirst.getPixel(0, 0)))
        assertEquals(255, Color.alpha(standardFirst.getPixel(standardFirst.width / 2, standardFirst.height / 2)))

        val standardSecond = NotificationBranding.getLargeIcon(app, isLiteMode = false)
        assertSame(standardFirst, standardSecond)

        val liteFirst = NotificationBranding.getLargeIcon(app, isLiteMode = true)
        assertNotNull(liteFirst)
        assertEquals(NotificationBranding.LITE_SIZE_PX, liteFirst!!.width)
        assertEquals(NotificationBranding.LITE_SIZE_PX, liteFirst.height)
        val liteSecond = NotificationBranding.getLargeIcon(app, isLiteMode = true)
        assertSame(liteFirst, liteSecond)

        assertEquals(2, NotificationBranding.computeInSampleSize(1080, 1080, 256))
        assertEquals(1, NotificationBranding.computeInSampleSize(512, 512, 256))
    }

    @Test
    fun helper_returnsNullInsteadOfCrashingWhenDecodingFails() {
        val throwingResult = NotificationBranding.getLargeIconWithDecoder(isLiteMode = false) {
            throw IllegalStateException("Simulated decode failure")
        }
        assertNull(throwingResult)

        val nullResult = NotificationBranding.getLargeIconWithDecoder(isLiteMode = true) { null }
        assertNull(nullResult)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun allNotificationTypes_respectPortraitToggleKeepSilhouetteAccentAndGenericText() {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val expectedAccent = ContextCompat.getColor(app, R.color.velora_notification_accent)

        val posters: List<Pair<String, (Boolean) -> Boolean>> = listOf(
            "writing" to { show -> ReminderNotifications.postWritingReminder(app, showPortrait = show, isLiteMode = false) },
            "backup_reminder" to { show -> ReminderNotifications.postBackupReminder(app, showPortrait = show, isLiteMode = false) },
            "backup_failed" to { show -> ReminderNotifications.postBackupFailed(app, showPortrait = show, isLiteMode = false) },
            "backup_attention" to { show -> ReminderNotifications.postBackupNeedsAttention(app, showPortrait = show, isLiteMode = false) },
            "letter_ready" to { show -> ReminderNotifications.postLetterReady(app, showPortrait = show, isLiteMode = false) },
            "weekly_review" to { show -> ReminderNotifications.postWeeklyReview(app, showPortrait = show, isLiteMode = false) },
            "year_recap" to { show -> ReminderNotifications.postYearRecap(app, showPortrait = show, isLiteMode = false) },
        )

        val secretWord = "SecretDiaryEntryText"
        for ((name, post) in posters) {
            notificationManager.cancelAll()
            assertTrue("Expected $name notification to post (portrait on)", post(true))
            val withPortrait = Shadows.shadowOf(notificationManager).allNotifications
            assertEquals("Expected 1 notification for $name", 1, withPortrait.size)
            val nOn = withPortrait.first()
            assertNotNull("Expected large icon when switch is ON for $name", nOn.getLargeIcon())
            assertEquals(Icon.TYPE_BITMAP, nOn.getLargeIcon().type)
            assertEquals(R.drawable.ic_notification_velora, nOn.smallIcon.resId)
            assertEquals(expectedAccent, nOn.color)
            assertEquals(Notification.VISIBILITY_SECRET, nOn.visibility)
            val title = nOn.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val text = nOn.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            assertFalse("Unexpected journal content in $name", title.contains(secretWord) || text.contains(secretWord))
            assertFalse("Unexpected digits in $name text: $text", text.any { it.isDigit() })

            notificationManager.cancelAll()
            assertTrue("Expected $name notification to post (portrait off)", post(false))
            val withoutPortrait = Shadows.shadowOf(notificationManager).allNotifications
            assertEquals("Expected 1 notification for $name", 1, withoutPortrait.size)
            val nOff = withoutPortrait.first()
            assertNull("Expected no large icon when switch is OFF for $name", nOff.getLargeIcon())
            assertEquals(R.drawable.ic_notification_velora, nOff.smallIcon.resId)
            assertEquals(expectedAccent, nOff.color)
            assertEquals(Notification.VISIBILITY_SECRET, nOff.visibility)
        }
    }

    @Test
    fun sourceAudit_noNotificationBuilderOutsideSharedBuilder() {
        val root = findRepoRoot()
        val srcDir = File(root, "app/src/main/java")
        val builderRegex = Regex("""\b(?:NotificationCompat|Notification)\.Builder\s*\(""")
        val hits = mutableListOf<String>()
        srcDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                    if (builderRegex.containsMatchIn(line)) {
                        hits.add("${file.relativeTo(root).invariantSeparatorsPath}:${idx + 1}")
                    }
                }
            }
        assertEquals(
            "All notifications must be built strictly through ReminderNotifications.buildNotification (found: $hits)",
            1,
            hits.size,
        )
        assertTrue(
            "Expected single builder in ReminderNotifications.kt, found: $hits",
            hits.first().endsWith("reminders/ReminderNotifications.kt", ignoreCase = false) ||
                hits.first().contains("reminders/ReminderNotifications.kt:"),
        )
    }

    @Test
    fun backupRoundTrip_preservesPortraitSwitchAndHandlesOlderBackups() = runBlocking {
        // Older JSON settings block without showNotificationPortrait decodes safely with null.
        val legacyJson = """{"weekStart":"monday","showPromptOfTheDay":true}"""
        val decodedLegacy = Json { ignoreUnknownKeys = true }.decodeFromString<BackupSettings>(legacyJson)
        assertNull(decodedLegacy.showNotificationPortrait)

        val source = newTestDevice()
        assertTrue(source.settings.settings.first().showNotificationPortrait)
        source.settings.setShowNotificationPortrait(false)
        assertFalse(source.settings.settings.first().showNotificationPortrait)
        source.db.entryDao().insertEntry(
            EntryEntity(
                title = "Note",
                body = "Body",
                mood = 4,
                entryDate = "2026-12-19",
                createdAt = 1_766_000_000_000L,
                updatedAt = 1_766_000_000_000L,
            ),
        )

        val backupFile = tempFolder.newFile("portrait_roundtrip.journalbackup")
        val pass = "correct horse battery"
        source.backup.exportToFile(backupFile, pass.toCharArray())

        val target = newTestDevice()
        assertTrue(target.settings.settings.first().showNotificationPortrait)
        val parsed = target.backup.inspectFile(backupFile, pass.toCharArray())
        assertEquals(5, parsed.manifest.formatVersion)
        target.backup.applyRestore(parsed, RestoreMode.REPLACE, applyTheme = true, applySettings = true)
        assertFalse(target.settings.settings.first().showNotificationPortrait)

        // Applying an older backup settings object (null field) must leave the local preference untouched.
        target.settings.setShowNotificationPortrait(false)
        target.settings.applyRestoredPreferences(
            showNotificationPortrait = decodedLegacy.showNotificationPortrait,
        )
        assertFalse(target.settings.settings.first().showNotificationPortrait)

        target.settings.setShowNotificationPortrait(true)
        target.settings.applyRestoredPreferences(
            showNotificationPortrait = decodedLegacy.showNotificationPortrait,
        )
        assertTrue(target.settings.settings.first().showNotificationPortrait)
    }

    private data class TestDevice(
        val db: JournalDatabase,
        val settings: SettingsRepository,
        val backup: BackupManager,
    )

    private fun newTestDevice(): TestDevice {
        val id = UUID.randomUUID().toString()
        val noBackup = tempFolder.newFolder("nb_$id")
        val cache = tempFolder.newFolder("cache_$id")
        val ctx = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = noBackup
            override fun getCacheDir(): File = cache
            override fun getApplicationContext(): Context = this
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined).also(scopes::add)
        val ds = PreferenceDataStoreFactory.create(scope = scope) { File(noBackup, "prefs.preferences_pb") }
        val settings = SettingsRepository(ds)
        val db = Room.inMemoryDatabaseBuilder(ctx, JournalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
            .also(databases::add)
        val wrapSecret = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val keyManager = MediaKeyManager(
            context = ctx,
            wrapKey = { plain, aad -> wrapAes(wrapSecret, plain, aad) },
            unwrapKey = { blob, aad -> unwrapAes(wrapSecret, blob, aad) },
        )
        val mediaStore = MediaStore(
            context = ctx,
            keyManager = keyManager,
            chunkSize = 4096,
            freeSpaceProvider = { 4L * 1024L * 1024L * 1024L },
        )
        val bitmapCache = MediaBitmapCache(mediaStore)
        val attachmentRepo = AttachmentRepository(ctx, db, mediaStore, bitmapCache, Dispatchers.Unconfined) {
            1_766_000_000_000L
        }
        val safetyStore = SafetySnapshotStore(
            snapshotFile = File(noBackup, "safety_snapshot.bin"),
            wrapKey = SnapshotKeyWrapper { plain, aad -> wrapAes(wrapSecret, plain, aad) },
            unwrapKey = SnapshotKeyUnwrapper { blob, aad -> unwrapAes(wrapSecret, blob, aad) },
        )
        val backup = BackupManager(
            context = ctx,
            database = db,
            settingsRepository = settings,
            crypto = fastCrypto,
            safetySnapshotStore = safetyStore,
            mediaStore = mediaStore,
            attachmentRepository = attachmentRepo,
            mediaBitmapCache = bitmapCache,
            ioDispatcher = Dispatchers.Unconfined,
            clockMillis = { 1_766_000_000_000L },
        )
        return TestDevice(db, settings, backup)
    }

    private fun wrapAes(secret: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(secret, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD(aad)
        val ct = c.doFinal(plaintext)
        return ByteBuffer.allocate(4 + iv.size + ct.size).putInt(iv.size).put(iv).put(ct).array()
    }

    private fun unwrapAes(secret: ByteArray, blob: ByteArray, aad: ByteArray): ByteArray {
        val buf = ByteBuffer.wrap(blob)
        val iv = ByteArray(buf.int).also { buf.get(it) }
        val ct = ByteArray(buf.remaining()).also { buf.get(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(secret, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD(aad)
        return c.doFinal(ct)
    }

    private fun findRepoRoot(): File {
        var dir: File? = File(".").canonicalFile
        while (dir != null) {
            if (File(dir, "gradle/libs.versions.toml").isFile && File(dir, "app/build.gradle.kts").isFile) {
                return dir
            }
            dir = dir.parentFile
        }
        error("Could not locate repository root")
    }
}
