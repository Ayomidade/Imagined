package com.ayomidade.journal.android.media

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.AttachmentState
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.Mood
import kotlinx.coroutines.Dispatchers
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class AttachmentLifecycleTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: JournalDatabase
    private lateinit var mediaStore: MediaStore
    private lateinit var attachmentRepo: AttachmentRepository
    private lateinit var journalRepo: JournalRepository
    private var freeSpaceBytes: Long = 2L * 1024L * 1024L * 1024L
    private val clock = AtomicLong(1_700_000_000_000L)
    private lateinit var sampleJpeg: ByteArray

    @Before
    fun setUp() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val noBackup = tempFolder.newFolder("nobackup_${System.nanoTime()}")
        val cache = tempFolder.newFolder("cache_${System.nanoTime()}")
        val wrapped = object : ContextWrapper(baseContext) {
            override fun getNoBackupFilesDir(): File = noBackup
            override fun getCacheDir(): File = cache
            override fun getApplicationContext(): Context = this
        }

        database = JournalDatabase.buildInMemory(wrapped)
        val keyManager = MediaKeyManager(
            context = wrapped,
            wrapKey = { plain, _ -> plain.copyOf() },
            unwrapKey = { payload, _ -> payload.copyOf() },
        )
        mediaStore = MediaStore(
            context = wrapped,
            keyManager = keyManager,
            chunkSize = 4096,
            freeSpaceProvider = { freeSpaceBytes },
        )
        val bitmapCache = MediaBitmapCache(mediaStore)
        attachmentRepo = AttachmentRepository(
            context = wrapped,
            database = database,
            mediaStore = mediaStore,
            bitmapCache = bitmapCache,
            ioDispatcher = Dispatchers.Unconfined,
            clockMillis = { clock.addAndGet(1_000L) },
        )
        journalRepo = JournalRepository(
            database = database,
            onAttachmentsPurged = { uuids -> attachmentRepo.purgeFiles(uuids) },
            clockMillis = { clock.addAndGet(1_000L) },
        )
        sampleJpeg = ByteArrayOutputStream().use { out ->
            val bmp = Bitmap.createBitmap(120, 90, Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(Color.rgb(90, 120, 150))
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            bmp.recycle()
            out.toByteArray()
        }
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun attachmentLimit_rejectsSeventhItemAndKeepsSix() = runBlocking {
        repeat(4) { addSamplePhoto(entryId = null) }
        repeat(2) { addSampleAudio(entryId = null, durationMs = 5_000L) }
        assertEquals(6, attachmentRepo.countActiveForOwner(null))

        try {
            addSamplePhoto(entryId = null)
            fail("Expected MediaException.LimitReached on 7th attachment")
        } catch (_: MediaException.LimitReached) {
            // Expected.
        }
        assertEquals(6, attachmentRepo.countActiveForOwner(null))
        assertEquals(6, mediaStore.listMediaFileNames().size)
    }

    @Test
    fun lowSpace_rejectsAddingPhoto() = runBlocking {
        freeSpaceBytes = MediaLimits.MIN_FREE_SPACE_BYTES - 1L
        try {
            addSamplePhoto(entryId = null)
            fail("Expected MediaException.LowSpace")
        } catch (_: MediaException.LowSpace) {
            // Expected.
        }
        assertEquals(0, database.attachmentDao().getAllOnce().size)
    }

    @Test
    fun draft_saveTransfersOwnershipAndDiscardDeletesFiles() = runBlocking {
        journalRepo.saveDraft(null, "Draft 1", "Body", Mood.GOOD, CalendarDate(2026, 12, 17), emptyList())
        val savedPhoto = addSamplePhoto(entryId = null)
        assertNull(savedPhoto.entryId)
        assertEquals(Draft.NEW_ENTRY_KEY, savedPhoto.draftKey)

        val entryId = journalRepo.createEntry("Saved", "Body", Mood.GOOD, CalendarDate(2026, 12, 17), emptyList())
        val attached = attachmentRepo.observeActiveForEntry(entryId).first()
        assertEquals(1, attached.size)
        assertEquals(savedPhoto.uuid, attached.first().uuid)
        assertEquals(entryId, attached.first().entryId)
        assertNull(attached.first().draftKey)

        // Start a new draft with a photo and discard it; row and encrypted files must be deleted.
        journalRepo.saveDraft(null, "Discard me", "", Mood.LOW, CalendarDate(2026, 12, 17), emptyList())
        val discardedPhoto = addSamplePhoto(entryId = null)
        assertTrue(mediaStore.mediaFileExists(discardedPhoto.uuid))
        assertTrue(mediaStore.thumbFileExists(discardedPhoto.uuid))

        journalRepo.deleteDraft(null)
        assertNull(database.attachmentDao().findByUuid(discardedPhoto.uuid))
        assertFalse(mediaStore.mediaFileExists(discardedPhoto.uuid))
        assertFalse(mediaStore.thumbFileExists(discardedPhoto.uuid))
        // Earlier saved entry's attachment remains untouched.
        assertTrue(mediaStore.mediaFileExists(savedPhoto.uuid))
    }

    @Test
    fun deleteEntry_undoRestoresAndPurgeRemovesFiles() = runBlocking {
        val photo = addSamplePhoto(entryId = null)
        val audio = addSampleAudio(entryId = null, durationMs = 10_000L)
        val entryId = journalRepo.createEntry("Entry", "Text", Mood.STEADY, CalendarDate(2026, 12, 17), emptyList())

        // Delete entry -> attachments become PENDING_DELETE, files still exist during undo window.
        val snapshot = journalRepo.deleteEntry(entryId)!!
        assertTrue(mediaStore.mediaFileExists(photo.uuid))
        assertTrue(mediaStore.mediaFileExists(audio.uuid))
        val pendingRow = database.attachmentDao().findByUuid(photo.uuid)!!
        assertEquals(AttachmentState.PENDING_DELETE.storageValue, pendingRow.state)
        assertNull(pendingRow.entryId)

        // Undo restore brings them back as ACTIVE attached to the entry.
        journalRepo.restoreEntry(snapshot)
        val restored = attachmentRepo.observeActiveForEntry(entryId).first()
        assertEquals(setOf(photo.uuid, audio.uuid), restored.map { it.uuid }.toSet())

        // Delete again without undo and purge -> DB rows and files are removed.
        val snapshot2 = journalRepo.deleteEntry(entryId)!!
        journalRepo.purgeDeletedEntryAttachments(snapshot2)
        assertNull(database.attachmentDao().findByUuid(photo.uuid))
        assertNull(database.attachmentDao().findByUuid(audio.uuid))
        assertFalse(mediaStore.mediaFileExists(photo.uuid))
        assertFalse(mediaStore.thumbFileExists(photo.uuid))
        assertFalse(mediaStore.mediaFileExists(audio.uuid))
    }

    @Test
    fun orphanCleanup_deletesUnreferencedFilesAndTracksMissingFiles() = runBlocking {
        val photo = addSamplePhoto(entryId = null)
        val entryId = journalRepo.createEntry("Entry", "Text", Mood.BRIGHT, CalendarDate(2026, 12, 17), emptyList())
        assertNotNull(entryId)

        // Plant an unreferenced encrypted media file and thumb file.
        val orphanUuid = UUID.randomUUID().toString()
        mediaStore.writeMediaBytes(orphanUuid, "orphan".toByteArray())
        mediaStore.writeThumbnailBytes(orphanUuid, "orphan-thumb".toByteArray())
        assertTrue(mediaStore.mediaFileExists(orphanUuid))
        assertTrue(mediaStore.thumbFileExists(orphanUuid))

        // Back up the valid photo's encrypted file bytes, then delete it on disk to simulate missing file.
        val backupBytes = mediaStore.mediaFile(photo.uuid).readBytes()
        assertTrue(mediaStore.mediaFile(photo.uuid).delete())

        val result1 = attachmentRepo.runOrphanCleanup()
        assertEquals(1, result1.removedMediaFiles)
        assertEquals(1, result1.removedThumbFiles)
        assertEquals(1, result1.markedMissingCount)
        assertEquals(0, result1.restoredFoundCount)
        assertFalse(mediaStore.mediaFileExists(orphanUuid))
        assertFalse(mediaStore.thumbFileExists(orphanUuid))
        assertTrue(database.attachmentDao().findByUuid(photo.uuid)!!.isFileMissing)

        // Restore the missing file -> cleanup clears isFileMissing.
        mediaStore.mediaFile(photo.uuid).writeBytes(backupBytes)
        val result2 = attachmentRepo.runOrphanCleanup()
        assertEquals(0, result2.markedMissingCount)
        assertEquals(1, result2.restoredFoundCount)
        assertFalse(database.attachmentDao().findByUuid(photo.uuid)!!.isFileMissing)
    }

    private suspend fun addSamplePhoto(entryId: Long?): Attachment =
        attachmentRepo.addPhotoFromStream(entryId) { ByteArrayInputStream(sampleJpeg) }

    private suspend fun addSampleAudio(entryId: Long?, durationMs: Long): Attachment {
        val tmp = mediaStore.createAudioTempFile()
        tmp.writeBytes(ByteArray(2048) { (it * 3).toByte() })
        val attachment = attachmentRepo.addVoiceNoteFromTempFile(entryId, tmp, durationMs)
        // Temp file must be deleted immediately after encryption.
        assertFalse(tmp.exists())
        return attachment
    }
}
