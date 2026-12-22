package com.ayomidade.journal.android.patterns

import android.content.Context
import android.content.ContextWrapper
import androidx.core.app.NotificationCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.backup.BackupCrypto
import com.ayomidade.journal.android.backup.BackupManager
import com.ayomidade.journal.android.backup.BackupSettings
import com.ayomidade.journal.android.backup.RestoreMode
import com.ayomidade.journal.android.backup.SafetySnapshotStore
import com.ayomidade.journal.android.backup.SnapshotKeyUnwrapper
import com.ayomidade.journal.android.backup.SnapshotKeyWrapper
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.reminders.ReminderNotifications
import com.ayomidade.journal.android.reminders.ReminderScheduleCalculator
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
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class PatternsBackupAndNotificationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var baseContext: Context
    private val scopes = mutableListOf<CoroutineScope>()
    private val databases = mutableListOf<JournalDatabase>()
    private val fastCrypto = BackupCrypto(defaultIterations = 200, minIterations = 200, defaultChunkSize = 65_536)

    private class Device(
        val settings: SettingsRepository,
        val backup: BackupManager,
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
        val mediaStore = MediaStore(ctx, keyManager, freeSpaceProvider = { 4L * 1024L * 1024L * 1024L })
        val bitmapCache = MediaBitmapCache(mediaStore)
        val attachmentRepo = AttachmentRepository(ctx, db, mediaStore, bitmapCache, Dispatchers.Unconfined) { 1_765_000_000_000L }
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
            clockMillis = { 1_765_000_000_000L },
        )
        return Device(settings, backup)
    }

    @Test
    fun backupRoundTrip_preservesAll6PatternsPreferences_andExcludesLastNotifiedDate() = runBlocking {
        val source = newDevice()
        source.settings.setPatternsEnabled(false)
        source.settings.setPatternTypeHidden(PatternType.RECOVERY, true)
        source.settings.setPatternTypeHidden(PatternType.TIME_OF_DAY, true)
        source.settings.setWeeklyReviewEnabled(false)
        source.settings.setWeeklyReviewNotificationEnabled(true)
        source.settings.setWeeklyReviewNotificationTime(20, 15)
        source.settings.setLastWeeklyReviewNotificationDate("2026-06-28")

        val file = File(tempFolder.root, "patterns_v5.journalbackup")
        val pass = "patterns-pass-123"
        source.backup.exportToFile(file, pass.toCharArray())

        val target = newDevice()
        target.settings.setLastWeeklyReviewNotificationDate("2026-06-07")
        val parsed = target.backup.inspectFile(file, pass.toCharArray())
        assertEquals(6, parsed.manifest.formatVersion)
        target.backup.applyRestore(parsed, RestoreMode.REPLACE, applyTheme = true)

        val restored = target.settings.settings.first()
        assertFalse(restored.patternsEnabled)
        assertEquals(setOf(PatternType.RECOVERY, PatternType.TIME_OF_DAY), restored.hiddenPatternTypes)
        assertFalse(restored.weeklyReviewEnabled)
        assertTrue(restored.weeklyReviewNotificationEnabled)
        assertEquals(20, restored.weeklyReviewNotificationHour)
        assertEquals(15, restored.weeklyReviewNotificationMinute)
        // Local-only delivery tracker is never overwritten from backup
        assertEquals("2026-06-07", restored.lastWeeklyReviewNotificationDateIso)
    }

    @Test
    fun olderBackupSettingsJson_leavesNewFieldsNullAndCompatible() = runBlocking {
        val json = Json { ignoreUnknownKeys = true }
        val legacy = json.decodeFromString<BackupSettings>(
            """{"themeMode":"dark","dynamicColor":false,"weekStart":"monday"}""",
        )
        assertNull(legacy.patternsEnabled)
        assertNull(legacy.hiddenPatternTypes)
        assertNull(legacy.weeklyReviewEnabled)
        assertNull(legacy.weeklyReviewNotificationEnabled)
        assertNull(legacy.weeklyReviewNotificationHour)
        assertNull(legacy.weeklyReviewNotificationMinute)

        val dev = newDevice()
        dev.settings.setPatternsEnabled(false)
        dev.settings.setWeeklyReviewNotificationEnabled(true)
        dev.settings.applyRestoredPreferences(
            patternsEnabled = legacy.patternsEnabled,
            hiddenPatternTypes = legacy.hiddenPatternTypes?.mapNotNull { PatternType.fromStorage(it) }?.toSet(),
            weeklyReviewEnabled = legacy.weeklyReviewEnabled,
            weeklyReviewNotificationEnabled = legacy.weeklyReviewNotificationEnabled,
            weeklyReviewNotificationHour = legacy.weeklyReviewNotificationHour,
            weeklyReviewNotificationMinute = legacy.weeklyReviewNotificationMinute,
        )
        val after = dev.settings.settings.first()
        assertFalse(after.patternsEnabled)
        assertTrue(after.weeklyReviewNotificationEnabled)
    }

    @Test
    fun weeklyReviewNotification_isGenericSecretAndContainsNoDigits() {
        val notif = ReminderNotifications.buildWeeklyReviewNotification(baseContext)
        val text = notif.extras.getCharSequence(NotificationCompat.EXTRA_TEXT)?.toString().orEmpty()
        assertEquals("Your week is ready.", text)
        assertEquals(NotificationCompat.VISIBILITY_SECRET, notif.visibility)
        assertFalse("Notification must not contain any digits", text.any { it.isDigit() })
    }

    @Test
    fun weeklyReviewAlarm_schedulesNextSundayIncludingAcrossDst() {
        val ny = ZoneId.of("America/New_York")
        // Sunday before 19:00 -> same Sunday at 19:00
        val sameDay = ReminderScheduleCalculator.nextWeeklyReviewAlarm(
            now = ZonedDateTime.of(2026, 6, 28, 12, 0, 0, 0, ny),
            hour = 19,
            minute = 0,
        )
        assertEquals(DayOfWeek.SUNDAY, sameDay.dayOfWeek)
        assertEquals(28, sameDay.dayOfMonth)
        assertEquals(19, sameDay.hour)

        // Sunday at 19:00 -> next Sunday
        val nextWeek = ReminderScheduleCalculator.nextWeeklyReviewAlarm(
            now = ZonedDateTime.of(2026, 6, 28, 19, 0, 0, 0, ny),
            hour = 19,
            minute = 0,
        )
        assertEquals(DayOfWeek.SUNDAY, nextWeek.dayOfWeek)
        assertEquals(5, nextWeek.dayOfMonth)
        assertEquals(7, nextWeek.monthValue)

        // Across fall-back DST boundary (Nov 1 2026 in NY)
        val dst = ReminderScheduleCalculator.nextWeeklyReviewAlarm(
            now = ZonedDateTime.of(2026, 10, 26, 10, 0, 0, 0, ny),
            hour = 19,
            minute = 30,
        )
        assertEquals(DayOfWeek.SUNDAY, dst.dayOfWeek)
        assertEquals(1, dst.dayOfMonth)
        assertEquals(11, dst.monthValue)
        assertEquals(19, dst.hour)
        assertEquals(30, dst.minute)
    }
}
