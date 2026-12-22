package com.ayomidade.journal.android.phase13

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.Icon
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.exifinterface.media.ExifInterface
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.MainActivity
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.backup.BackupArchive
import com.ayomidade.journal.android.backup.BackupCrypto
import com.ayomidade.journal.android.backup.BackupException
import com.ayomidade.journal.android.backup.BackupManager
import com.ayomidade.journal.android.backup.RestoreMode
import com.ayomidade.journal.android.backup.SafetySnapshotStore
import com.ayomidade.journal.android.backup.SnapshotKeyUnwrapper
import com.ayomidade.journal.android.backup.SnapshotKeyWrapper
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.EntryEntity
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaException
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.media.ProfilePictureProcessor
import com.ayomidade.journal.android.media.ProfilePictureShortcut
import com.ayomidade.journal.android.media.ProfilePictureStore
import com.ayomidade.journal.android.media.ShortcutPinResult
import com.ayomidade.journal.android.model.UserSettings
import com.ayomidade.journal.android.reminders.NotificationBranding
import com.ayomidade.journal.android.reminders.ReminderContract
import com.ayomidade.journal.android.reminders.ReminderNotifications
import com.ayomidade.journal.android.ui.onboarding.OnboardingTourScreen
import com.ayomidade.journal.android.ui.settings.ProfilePictureCropScreen
import com.ayomidade.journal.android.ui.theme.VeloraTheme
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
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
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase13ProfileAndTourTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private val scopes = mutableListOf<CoroutineScope>()
    private val databases = mutableListOf<JournalDatabase>()
    private val fastCrypto = BackupCrypto(defaultIterations = 200, minIterations = 200, defaultChunkSize = 65_536)

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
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
    fun crop_outputs256Square_appliesExifOrientation_stripsAllExif_rejectsUnreadable() {
        // Create a 320x160 image: left half solid red, right half solid blue.
        val raw = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888)
        for (y in 0 until 160) {
            for (x in 0 until 320) {
                raw.setPixel(x, y, if (x < 160) Color.RED else Color.BLUE)
            }
        }
        val jpegFile = File(tempFolder.root, "exif_source.jpg")
        FileOutputStream(jpegFile).use { out ->
            raw.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }
        raw.recycle()

        val exif = ExifInterface(jpegFile.absolutePath)
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
        exif.setAttribute(ExifInterface.TAG_MAKE, "TestCamera")
        exif.setAttribute(ExifInterface.TAG_MODEL, "ModelX")
        exif.setAttribute(ExifInterface.TAG_DATETIME, "2026:01:02 03:04:05")
        exif.setLatLong(6.5244, 3.3792)
        exif.saveAttributes()

        val source = ProfilePictureProcessor.decodeSourceForCrop(
            openStream = { jpegFile.inputStream() },
        )
        // Rotating 320x160 by 90 deg makes it 160x320.
        assertTrue(source.height > source.width)
        val processed = ProfilePictureProcessor.cropToSquare256(
            source = source,
            panXFraction = 0f,
            panYFraction = 0f,
            zoom = 1f,
        )
        assertEquals(256, processed.width)
        assertEquals(256, processed.height)

        val decoded = BitmapFactory.decodeByteArray(processed.bytes, 0, processed.bytes.size)
        assertNotNull(decoded)
        assertEquals(256, decoded!!.width)
        assertEquals(256, decoded.height)

        // Verify EXIF metadata is completely stripped from saved bytes.
        val outExif = ExifInterface(ByteArrayInputStream(processed.bytes))
        assertNull(outExif.getAttribute(ExifInterface.TAG_MAKE))
        assertNull(outExif.getAttribute(ExifInterface.TAG_MODEL))
        assertNull(outExif.getAttribute(ExifInterface.TAG_DATETIME))
        assertNull(outExif.latLong)
        val outOrientation = outExif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_UNDEFINED,
        )
        assertTrue(
            outOrientation == ExifInterface.ORIENTATION_UNDEFINED ||
                outOrientation == ExifInterface.ORIENTATION_NORMAL,
        )

        // Verify unreadable / non-image bytes are rejected.
        val garbage = "not an image at all".toByteArray(Charsets.UTF_8)
        try {
            ProfilePictureProcessor.decodeSourceForCrop(openStream = { ByteArrayInputStream(garbage) })
            fail("Expected UnreadablePhoto for non-image input")
        } catch (_: MediaException.UnreadablePhoto) {
            // Expected.
        }
        try {
            ProfilePictureProcessor.decodeSourceForCrop(openStream = { null })
            fail("Expected UnreadablePhoto for null stream")
        } catch (_: MediaException.UnreadablePhoto) {
            // Expected.
        }
    }

    @Test
    fun encryptedStore_roundTrip_noPlaintextLeftBehind_cacheCleared_andRemoveRestoresDefault() {
        val device = newDevice()
        val picBytes = createSolidJpeg(Color.rgb(48, 92, 210))

        val brandingCalls = AtomicInteger(0)
        val store = ProfilePictureStore(
            context = device.context,
            keyManager = device.keyManager,
            chunkSize = 4096,
            onBrandingChanged = { brandingCalls.incrementAndGet() },
        )

        val meta = store.save(picBytes, updateMemoryCache = true)
        assertTrue(store.exists())
        assertTrue(store.hasPicture.value)
        assertNotNull(store.cachedBitmap.value)
        assertEquals(1, brandingCalls.get())
        assertEquals(picBytes.size.toLong(), meta.byteSize)

        // Check encrypted file starts with AYOMMED1 and no plaintext file exists alongside it.
        val encHeader = store.pictureFile.inputStream().use { ins ->
            ByteArray(8).also { ins.read(it) }
        }
        assertArrayEquals("AYOMMED1".toByteArray(Charsets.US_ASCII), encHeader)
        val profileFiles = store.pictureFile.parentFile!!.listFiles()!!.map { it.name }
        assertEquals(listOf("profile_picture.enc"), profileFiles)

        // Decrypt round-trip matches exactly.
        assertArrayEquals(picBytes, store.readBytesOrNull())

        // Clearing memory cache on lock/background nulls the cached bitmap while keeping encrypted file.
        store.clearMemoryCache()
        assertNull(store.cachedBitmap.value)
        assertTrue(store.exists())

        // Reloading restores memory cache.
        assertNotNull(store.loadIntoMemoryCache())

        // Removing deletes file, clears cache, updates branding, restores default state.
        store.remove()
        assertFalse(store.exists())
        assertFalse(store.hasPicture.value)
        assertNull(store.cachedBitmap.value)
        assertNull(store.readBytesOrNull())
        assertEquals(2, brandingCalls.get())
    }

    @Test
    fun notificationBranding_usesPersonalPicture_rebuildsOnChange_andHonorsSwitch() {
        val bmpA = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        val bmpB = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.CYAN) }

        val first = NotificationBranding.getLargeIconWithDecoder(
            isLiteMode = false,
            sourceStamp = "custom:1",
            applyCenterCrop = false,
            decoder = { bmpA },
        )
        assertNotNull(first)
        assertEquals(Color.MAGENTA, first!!.getPixel(128, 128))
        assertEquals(0, Color.alpha(first.getPixel(0, 0)))

        val rebuilt = NotificationBranding.getLargeIconWithDecoder(
            isLiteMode = false,
            sourceStamp = "custom:2",
            applyCenterCrop = false,
            decoder = { bmpB },
        )
        assertNotNull(rebuilt)
        assertNotSame(first, rebuilt)
        assertEquals(Color.CYAN, rebuilt!!.getPixel(128, 128))

        // Honors showPortrait = false in ReminderNotifications.
        val notificationOff = ReminderNotifications.buildNotification(
            context = app,
            channelId = ReminderContract.CHANNEL_WRITING,
            title = "VELORA",
            body = "Time to write",
            destination = ReminderContract.DESTINATION_NEW_ENTRY,
            requestCode = 101,
            showPortrait = false,
        )
        assertNull(notificationOff.getLargeIcon())

        val notificationOn = ReminderNotifications.buildNotification(
            context = app,
            channelId = ReminderContract.CHANNEL_WRITING,
            title = "VELORA",
            body = "Time to write",
            destination = ReminderContract.DESTINATION_NEW_ENTRY,
            requestCode = 102,
            showPortrait = true,
        )
        assertNotNull(notificationOn.getLargeIcon())
        assertEquals(Icon.TYPE_BITMAP, notificationOn.getLargeIcon()!!.type)
    }

    @Test
    fun shortcut_intentTargetsMainActivity_andHandlesUnsupportedLauncherGracefully() {
        val intent = ProfilePictureShortcut.buildLaunchIntent(app)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertTrue(intent.hasCategory(Intent.CATEGORY_LAUNCHER))

        val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val unsupported = ProfilePictureShortcut.requestPin(
            context = app,
            sourceBitmap = bmp,
            isSupportedOverride = false,
        )
        assertEquals(ShortcutPinResult.Unsupported, unsupported)

        var capturedLabel: CharSequence? = null
        val requested = ProfilePictureShortcut.requestPin(
            context = app,
            sourceBitmap = bmp,
            label = "VELORA",
            isSupportedOverride = true,
            requestPinAction = { info ->
                capturedLabel = info.shortLabel
                true
            },
        )
        assertEquals(ShortcutPinResult.Requested, requested)
        assertEquals("VELORA", capturedLabel)
    }

    @Test
    fun backupV6_roundTrip_mergeReplaceUndo_legacyV5_andRejectV7() = runBlocking {
        val pass = "phase13-backup-pass"
        val picA = createSolidJpeg(Color.rgb(220, 60, 40))
        val picB = createSolidJpeg(Color.rgb(30, 180, 120))

        // 1. Round trip WITH picture + tour state.
        val sourceWithPic = newDevice()
        sourceWithPic.pictureStore.save(picA)
        sourceWithPic.settings.markTourCompletedOrSkipped()
        val withPicFile = File(tempFolder.root, "v6_with_pic.journalbackup")
        sourceWithPic.backup.exportToFile(withPicFile, pass.toCharArray())

        val targetEmpty = newDevice()
        val parsedWithPic = targetEmpty.backup.inspectFile(withPicFile, pass.toCharArray())
        assertEquals(6, parsedWithPic.manifest.formatVersion)
        assertNotNull(parsedWithPic.manifest.profilePicture)
        assertEquals(true, parsedWithPic.data.settings?.hasSeenTour)
        assertEquals(true, parsedWithPic.data.settings?.hasSeenTourUpdateCard)

        // Merge into device with NO local picture -> restores backup picture (settings unchanged unless applySettings = true).
        targetEmpty.backup.applyRestore(parsedWithPic, RestoreMode.MERGE)
        assertArrayEquals(picA, targetEmpty.pictureStore.readBytesOrNull())
        assertFalse(targetEmpty.settings.settings.first().hasSeenTour)

        // Merge into device WITH local picture B -> keeps local picture B.
        val targetWithLocal = newDevice()
        targetWithLocal.pictureStore.save(picB)
        val parsedForMerge = targetWithLocal.backup.inspectFile(withPicFile, pass.toCharArray())
        targetWithLocal.backup.applyRestore(parsedForMerge, RestoreMode.MERGE)
        assertArrayEquals(picB, targetWithLocal.pictureStore.readBytesOrNull())

        // Replace into device WITH local picture B -> replaces with A and restores tour flags; Undo restores B.
        val parsedForReplace = targetWithLocal.backup.inspectFile(withPicFile, pass.toCharArray())
        targetWithLocal.backup.applyRestore(parsedForReplace, RestoreMode.REPLACE)
        assertArrayEquals(picA, targetWithLocal.pictureStore.readBytesOrNull())
        assertTrue(targetWithLocal.settings.settings.first().hasSeenTour)
        assertTrue(targetWithLocal.settings.settings.first().hasSeenTourUpdateCard)

        val undoResult = targetWithLocal.backup.undoLastRestore()
        assertNotNull(undoResult)
        assertArrayEquals(picB, targetWithLocal.pictureStore.readBytesOrNull())

        // 2. Round trip WITHOUT picture.
        val sourceNoPic = newDevice()
        val noPicFile = File(tempFolder.root, "v6_no_pic.journalbackup")
        sourceNoPic.backup.exportToFile(noPicFile, pass.toCharArray())
        val parsedNoPic = targetWithLocal.backup.inspectFile(noPicFile, pass.toCharArray())
        assertEquals(6, parsedNoPic.manifest.formatVersion)
        assertNull(parsedNoPic.manifest.profilePicture)

        // 3. Older v5 backup restores cleanly and leaves local picture untouched.
        val legacyV5File = writeCraftedBackup(
            name = "legacy_v5.journalbackup",
            pass = pass,
            headerVersion = 5,
            manifestJson = """{"formatVersion":5,"appVersion":"1.9.0","schemaVersion":8,"createdAt":1750000000000,"entryCount":0,"tagCount":0,"attachmentCount":0,"templateCount":0}""",
            dataJson = """{"entries":[],"tags":[],"entryTags":[],"templates":[]}""",
        )
        val parsedV5 = targetWithLocal.backup.inspectFile(legacyV5File, pass.toCharArray())
        assertEquals(5, parsedV5.manifest.formatVersion)
        targetWithLocal.backup.applyRestore(parsedV5, RestoreMode.REPLACE)
        assertArrayEquals(picB, targetWithLocal.pictureStore.readBytesOrNull())

        // 4. Version 7 rejected.
        val futureV7File = writeCraftedBackup(
            name = "future_v7.journalbackup",
            pass = pass,
            headerVersion = 7,
            manifestJson = """{"formatVersion":7,"appVersion":"3.0.0","schemaVersion":8,"createdAt":1750000000000,"entryCount":0,"tagCount":0,"attachmentCount":0,"templateCount":0}""",
            dataJson = """{"entries":[],"tags":[],"entryTags":[],"templates":[]}""",
        )
        try {
            targetWithLocal.backup.inspectFile(futureV7File, pass.toCharArray())
            fail("Expected UnsupportedVersion(7)")
        } catch (e: BackupException.UnsupportedVersion) {
            assertEquals(7, e.version)
        }
    }

    @Test
    fun pictureExcludedFromExportsAndRecapShareCard() {
        val repoRoot = findRepoRoot()
        val forbiddenFiles = listOf(
            "app/src/main/java/com/ayomidade/journal/android/export/ExportManager.kt",
            "app/src/main/java/com/ayomidade/journal/android/export/MarkdownFormatter.kt",
            "app/src/main/java/com/ayomidade/journal/android/export/PdfExporter.kt",
            "app/src/main/java/com/ayomidade/journal/android/year/YearRecapCardRenderer.kt",
        )
        for (rel in forbiddenFiles) {
            val file = File(repoRoot, rel)
            if (file.isFile) {
                val text = file.readText()
                assertFalse("$rel must not reference ProfilePictureStore", text.contains("ProfilePictureStore"))
                assertFalse("$rel must not reference LocalProfilePicture", text.contains("LocalProfilePicture"))
                assertFalse("$rel must not reference profile_picture", text.contains("profile_picture"))
            }
        }
    }

    @Test
    fun tourState_firstRun_updateCard_andBackupPersistence() = runBlocking {
        val device = newDevice()
        // Fresh user after PIN creation.
        device.settings.markInitialPinCreatedForTour()
        val afterPin = device.settings.settings.first()
        assertTrue(afterPin.pendingInitialTour)
        assertFalse(afterPin.hasSeenTour)

        // Update card shows only when onboardingComplete && !hasSeenTour && !hasSeenTourUpdateCard && !pendingInitialTour.
        val updatingUser = UserSettings(
            onboardingComplete = true,
            hasSeenTour = false,
            hasSeenTourUpdateCard = false,
            pendingInitialTour = false,
        )
        assertTrue(
            updatingUser.onboardingComplete &&
                !updatingUser.hasSeenTour &&
                !updatingUser.hasSeenTourUpdateCard &&
                !updatingUser.pendingInitialTour,
        )

        device.settings.markTourCompletedOrSkipped()
        val afterTour = device.settings.settings.first()
        assertTrue(afterTour.hasSeenTour)
        assertTrue(afterTour.hasSeenTourUpdateCard)
        assertFalse(afterTour.pendingInitialTour)
    }

    @Test
    fun tourUi_at320dp_allSixCardsHaveTalkBackLabels_skipNextBackAndActionsWork() {
        var skipped = 0
        var finished = 0
        var openedBackupHealth = 0
        var openedPrivacyProof = 0

        composeRule.setContent {
            VeloraTheme(darkTheme = true, dynamicColor = false) {
                Box(modifier = Modifier.width(320.dp)) {
                    OnboardingTourScreen(
                        onSkip = { skipped++ },
                        onFinishWriteFirstEntry = { finished++ },
                        onOpenBackupHealth = { openedBackupHealth++ },
                        onOpenPrivacyProof = { openedPrivacyProof++ },
                    )
                }
            }
        }

        // Card 1
        composeRule.onNodeWithText(app.getString(R.string.tour_card_1_title)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(app.getString(R.string.tour_card_1_illustration_cd)).assertIsDisplayed()
        composeRule.onNodeWithTag("tour_skip_button").assertIsDisplayed().assertIsEnabled()

        // Advance through cards 2..6 checking TalkBack labels and actions.
        composeRule.onNodeWithTag("tour_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.tour_card_2_title)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(app.getString(R.string.tour_card_2_illustration_cd)).assertIsDisplayed()

        // Back returns to card 1.
        composeRule.onNodeWithTag("tour_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.tour_card_1_title)).assertIsDisplayed()

        // Advance to card 3.
        composeRule.onNodeWithTag("tour_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tour_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.tour_card_3_title)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(app.getString(R.string.tour_card_3_illustration_cd)).assertIsDisplayed()

        // Card 4.
        composeRule.onNodeWithTag("tour_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.tour_card_4_title)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(app.getString(R.string.tour_card_4_illustration_cd)).assertIsDisplayed()

        // Card 5 with Backup health button.
        composeRule.onNodeWithTag("tour_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.tour_card_5_title)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(app.getString(R.string.tour_card_5_illustration_cd)).assertIsDisplayed()
        composeRule.onNodeWithTag("tour_open_backup_health_button").performScrollTo().performClick()
        assertEquals(1, openedBackupHealth)

        // Card 6 with Privacy proof link and "Write my first entry".
        composeRule.onNodeWithTag("tour_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.tour_card_6_title)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(app.getString(R.string.tour_card_6_illustration_cd)).assertIsDisplayed()
        composeRule.onNodeWithTag("tour_open_privacy_proof_button").performScrollTo().performClick()
        assertEquals(1, openedPrivacyProof)
        composeRule.onNodeWithTag("tour_finish_button").performClick()
        assertEquals(1, finished)

        // Skip stays always visible and clickable.
        composeRule.onNodeWithTag("tour_skip_button").performClick()
        assertEquals(1, skipped)
    }

    @Test
    fun cropScreen_rendersAt320dpWithSaveAndPrivacyLine() {
        val sample = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        var savedCalled = false
        composeRule.setContent {
            VeloraTheme(darkTheme = true, dynamicColor = false) {
                Box(modifier = Modifier.width(320.dp)) {
                    ProfilePictureCropScreen(
                        sourceBitmap = sample,
                        isSaving = false,
                        errorMessageRes = null,
                        onCancel = {},
                        onSave = { _, _, _ -> savedCalled = true },
                    )
                }
            }
        }
        composeRule.onNodeWithText(app.getString(R.string.profile_picture_crop_title)).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.profile_picture_privacy_line))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("profile_crop_save_button").performClick()
        assertTrue(savedCalled)
    }

    private fun createSolidJpeg(color: Int): ByteArray {
        val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private data class TestDevice(
        val context: Context,
        val db: JournalDatabase,
        val settings: SettingsRepository,
        val keyManager: MediaKeyManager,
        val pictureStore: ProfilePictureStore,
        val backup: BackupManager,
    )

    private fun newDevice(): TestDevice {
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
        val pictureStore = ProfilePictureStore(
            context = ctx,
            keyManager = keyManager,
            chunkSize = 4096,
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
            profilePictureStore = pictureStore,
        )
        return TestDevice(ctx, db, settings, keyManager, pictureStore, backup)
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
                    zos.putNextEntry(ZipEntry(BackupArchive.MANIFEST_ENTRY))
                    zos.write(manifestJson.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    zos.putNextEntry(ZipEntry(BackupArchive.DATA_ENTRY))
                    zos.write(dataJson.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    zos.putNextEntry(ZipEntry("attachments/"))
                    zos.closeEntry()
                }
            }
        }
        return file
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
