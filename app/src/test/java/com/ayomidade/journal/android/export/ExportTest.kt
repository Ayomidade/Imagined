package com.ayomidade.journal.android.export

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.AttachmentEntity
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Mood
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class ExportTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var baseContext: Context
    private val databases = mutableListOf<JournalDatabase>()
    private val random = SecureRandom()

    private class Harness(
        val cacheDir: File,
        val db: JournalDatabase,
        val repo: JournalRepository,
        val mediaStore: MediaStore,
        var vaultUnlocked: Boolean,
        val manager: ExportManager,
    )

    @Before
    fun setUp() {
        baseContext = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        databases.forEach { runCatching { it.close() } }
        databases.clear()
    }

    private fun newHarness(
        freeSpace: Long = 100L * 1024L * 1024L,
        vaultUnlocked: Boolean = false,
    ): Harness {
        val noBackup = tempFolder.newFolder("nb_${System.nanoTime()}")
        val cache = tempFolder.newFolder("cache_${System.nanoTime()}")
        val wrapped = object : ContextWrapper(baseContext) {
            override fun getNoBackupFilesDir(): File = noBackup
            override fun getCacheDir(): File = cache
            override fun getApplicationContext(): Context = this
        }
        val secret = ByteArray(32).also(random::nextBytes)
        val db = JournalDatabase.buildInMemory(wrapped).also(databases::add)
        val keyManager = MediaKeyManager(
            context = wrapped,
            wrapKey = { plain, aad -> wrapAes(secret, plain, aad) },
            unwrapKey = { payload, aad -> unwrapAes(secret, payload, aad) },
        )
        val mediaStore = MediaStore(
            context = wrapped,
            keyManager = keyManager,
            chunkSize = 4096,
            freeSpaceProvider = { freeSpace },
        )
        var now = 1_760_000_000_000L
        val repo = JournalRepository(
            database = db,
            clockMillis = { now.also { now += 1_000L } },
            ioDispatcher = Dispatchers.Unconfined,
        )
        var holder: Harness? = null
        val manager = ExportManager(
            context = wrapped,
            database = db,
            mediaStore = mediaStore,
            isVaultUnlocked = { holder?.vaultUnlocked ?: vaultUnlocked },
            todayProvider = { CalendarDate(2026, 12, 18) },
            ioDispatcher = Dispatchers.Unconfined,
            freeSpaceProvider = { freeSpace },
        )
        return Harness(cache, db, repo, mediaStore, vaultUnlocked, manager).also { holder = it }
    }

    @Test
    fun markdownExport_escapesFrontMatterPreservesUnicodeAndLinksMediaAndIndex() = runBlocking {
        val h = newHarness()
        val entryId = h.repo.createEntry(
            title = "Coffee: \"Morning\" [walk]",
            body = "Hello world!\nUnicode: \uD83C\uDF1F \u0645\u0631\u062D\u0628\u0627 \u65E5\u672C\u8A9E",
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 12, 17),
            tags = listOf("tag:with \"quotes\"\\slash", "Calm"),
        )
        // Duplicate slug on the same date to verify suffix deduplication.
        h.repo.createEntry(
            title = "Coffee: \"Morning\" [walk]",
            body = "Second cup.",
            mood = Mood.STEADY,
            entryDate = CalendarDate(2026, 12, 17),
            tags = emptyList(),
        )

        val photoUuid = UUID.randomUUID().toString()
        val photoBytes = "fake-jpeg-bytes".toByteArray()
        val photoSha = h.mediaStore.writeMediaBytes(photoUuid, photoBytes)
        h.db.attachmentDao().insert(
            AttachmentEntity(
                uuid = photoUuid,
                entryId = entryId,
                type = "photo",
                mimeType = "image/jpeg",
                byteSize = photoBytes.size.toLong(),
                width = 100,
                height = 100,
                sha256 = photoSha,
                createdAt = 1_760_000_005_000L,
            ),
        )

        val audioUuid = UUID.randomUUID().toString()
        val audioBytes = "fake-m4a-bytes".toByteArray()
        val audioSha = h.mediaStore.writeMediaBytes(audioUuid, audioBytes)
        h.db.attachmentDao().insert(
            AttachmentEntity(
                uuid = audioUuid,
                entryId = entryId,
                type = "audio",
                mimeType = "audio/mp4",
                byteSize = audioBytes.size.toLong(),
                durationMs = 42_000L,
                sha256 = audioSha,
                createdAt = 1_760_000_006_000L,
            ),
        )

        val missingUuid = UUID.randomUUID().toString()
        h.db.attachmentDao().insert(
            AttachmentEntity(
                uuid = missingUuid,
                entryId = entryId,
                type = "photo",
                mimeType = "image/jpeg",
                byteSize = 999L,
                sha256 = "0".repeat(64),
                createdAt = 1_760_000_007_000L,
                isFileMissing = true,
            ),
        )

        val outFile = File(tempFolder.root, "export.zip")
        val outcome = h.manager.exportToFile(
            file = outFile,
            request = ExportRequest(scope = ExportScope.All, format = ExportFormat.MARKDOWN),
            reauthVerified = true,
        )
        assertEquals(2, outcome.entryCount)
        assertEquals(2, outcome.attachmentCount)
        assertEquals(ExportFormat.MARKDOWN, outcome.format)

        val entries = readZipEntries(outFile)
        val firstName = "2026-12-17-coffee-morning-walk.md"
        val secondName = "2026-12-17-coffee-morning-walk-2.md"
        assertTrue(entries.containsKey("index.md"))
        assertTrue(entries.containsKey(firstName))
        assertTrue(entries.containsKey(secondName))
        assertArrayEquals(photoBytes, entries["media/$photoUuid.jpg"])
        assertArrayEquals(audioBytes, entries["media/$audioUuid.m4a"])
        assertFalse(entries.containsKey("media/$missingUuid.jpg"))

        val md = entries.getValue(firstName).toString(Charsets.UTF_8)
        assertTrue(md.contains("date: \"2026-12-17\""))
        assertTrue(md.contains("mood: \"Bright\""))
        assertTrue(md.contains("\"tag:with \\\"quotes\\\"\\\\slash\""))
        assertTrue(md.contains("\uD83C\uDF1F \u0645\u0631\u062D\u0628\u0627 \u65E5\u672C\u8A9E"))
        assertTrue(md.contains("![Photo](media/$photoUuid.jpg)"))
        assertTrue(md.contains("[Voice note, 0:00:42](media/$audioUuid.m4a)"))
        assertTrue(md.contains("*(Attachment missing)*"))

        val indexMd = entries.getValue("index.md").toString(Charsets.UTF_8)
        assertTrue(indexMd.contains("Entries: 2"))
        assertTrue(indexMd.contains("($firstName)"))
        assertTrue(indexMd.contains("($secondName)"))
        assertTrue(indexMd.contains("\\[walk\\]"))
    }

    @Test
    fun markdownExport_respectsAllFourScopes() = runBlocking {
        val h = newHarness()
        val id1 = h.repo.createEntry("Jan", "One", Mood.LOW, CalendarDate(2026, 1, 10), listOf("Work"))
        h.repo.createEntry("Feb", "Two", Mood.STEADY, CalendarDate(2026, 2, 10), listOf("Home"))
        h.repo.createEntry("Mar", "Three", Mood.BRIGHT, CalendarDate(2026, 3, 10), listOf("Work"))
        val workTag = h.db.entryDao().findTagByNormalizedName("work")!!

        val allZip = File(tempFolder.root, "all.zip")
        assertEquals(3, h.manager.exportToFile(allZip, ExportRequest(ExportScope.All), true).entryCount)

        val singleZip = File(tempFolder.root, "single.zip")
        assertEquals(
            1,
            h.manager.exportToFile(singleZip, ExportRequest(ExportScope.SingleEntry(id1)), true).entryCount,
        )

        val rangeZip = File(tempFolder.root, "range.zip")
        val rangeScope = ExportScope.DateRange(CalendarDate(2026, 1, 1), CalendarDate(2026, 2, 28))
        assertEquals(2, h.manager.exportToFile(rangeZip, ExportRequest(rangeScope), true).entryCount)

        val tagZip = File(tempFolder.root, "tag.zip")
        val tagScope = ExportScope.Tag(workTag.id, workTag.name, workTag.normalizedName)
        assertEquals(2, h.manager.exportToFile(tagZip, ExportRequest(tagScope), true).entryCount)
    }

    @Test
    @Config(shadows = [ShadowTestPdfDocument::class])
    fun pdfExport_writesDocumentWithLongTextUnicodePhotoVoiceAndMissing() = runBlocking {
        ShadowTestPdfDocument.reset()
        val h = newHarness()
        val longBody = "Paragraph line with repeated words. ".repeat(140) +
            "\n\uD83D\uDCDD \u0627\u0644\u0633\u0644\u0627\u0645 \u0639\u0644\u064A\u0643\u0645"
        val id1 = h.repo.createEntry("Long note", longBody, Mood.GOOD, CalendarDate(2026, 12, 1), listOf("Focus"))
        h.repo.createEntry("Short note", "Quick recap.", Mood.BRIGHT, CalendarDate(2026, 12, 17), emptyList())

        val bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        val jpegBytes = ByteArrayOutputStream().use { bos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, bos)
            bos.toByteArray()
        }
        bitmap.recycle()

        val photoUuid = UUID.randomUUID().toString()
        val photoSha = h.mediaStore.writeMediaBytes(photoUuid, jpegBytes)
        h.db.attachmentDao().insert(
            AttachmentEntity(
                uuid = photoUuid,
                entryId = id1,
                type = "photo",
                mimeType = "image/jpeg",
                byteSize = jpegBytes.size.toLong(),
                width = 24,
                height = 24,
                sha256 = photoSha,
                createdAt = 1_760_000_005_000L,
            ),
        )
        h.db.attachmentDao().insert(
            AttachmentEntity(
                uuid = UUID.randomUUID().toString(),
                entryId = id1,
                type = "audio",
                mimeType = "audio/mp4",
                byteSize = 2048L,
                durationMs = 42_000L,
                sha256 = "d".repeat(64),
                createdAt = 1_760_000_006_000L,
            ),
        )
        h.db.attachmentDao().insert(
            AttachmentEntity(
                uuid = UUID.randomUUID().toString(),
                entryId = id1,
                type = "photo",
                mimeType = "image/jpeg",
                byteSize = 512L,
                sha256 = "e".repeat(64),
                createdAt = 1_760_000_007_000L,
                isFileMissing = true,
            ),
        )

        val pdfFile = File(tempFolder.root, "journal.pdf")
        val outcome = h.manager.exportToFile(
            file = pdfFile,
            request = ExportRequest(scope = ExportScope.All, format = ExportFormat.PDF),
            reauthVerified = true,
        )
        assertEquals(2, outcome.entryCount)
        assertEquals(2, outcome.attachmentCount)
        assertEquals(ExportFormat.PDF, outcome.format)
        assertTrue(pdfFile.exists() && pdfFile.length() > 0L)
        val bytes = pdfFile.readBytes()
        assertTrue(bytes.size >= 5 && String(bytes, 0, 5, Charsets.US_ASCII) == "%PDF-")
        assertTrue("Expected cover plus at least one entry page", ShadowTestPdfDocument.finishedPages >= 2)
        assertEquals(1, ShadowTestPdfDocument.drawnBitmaps)
        assertTrue(ShadowTestPdfDocument.closed)
        assertTrue(ShadowTestPdfDocument.coverHasTitle)
    }

    @Test
    fun export_enforcesReauthAndVaultGating() = runBlocking {
        val h = newHarness(vaultUnlocked = false)
        h.repo.createEntry("Visible", "Open", Mood.GOOD, CalendarDate(2026, 12, 17), emptyList())
        val hiddenId = h.repo.createEntry("Hidden", "Secret", Mood.LOW, CalendarDate(2026, 12, 17), emptyList(), hidden = true)

        val out = File(tempFolder.root, "gate.zip")
        try {
            h.manager.exportToFile(out, ExportRequest(), reauthVerified = false)
            fail("Expected AuthRequired")
        } catch (_: ExportException.AuthRequired) {
            assertFalse(out.exists())
        }

        try {
            h.manager.exportToFile(out, ExportRequest(includeHidden = true), reauthVerified = true)
            fail("Expected VaultLocked")
        } catch (_: ExportException.VaultLocked) {
            assertFalse(out.exists())
        }

        try {
            h.manager.exportToFile(out, ExportRequest(scope = ExportScope.SingleEntry(hiddenId)), reauthVerified = true)
            fail("Expected VaultLocked for single hidden entry while locked")
        } catch (_: ExportException.VaultLocked) {
            assertFalse(out.exists())
        }

        // Unlock vault: default includeHidden = false still excludes hidden entries.
        h.vaultUnlocked = true
        val visibleOnly = File(tempFolder.root, "visible_only.zip")
        assertEquals(1, h.manager.exportToFile(visibleOnly, ExportRequest(includeHidden = false), true).entryCount)
        assertFalse(readZipEntries(visibleOnly).keys.any { it.contains("hidden") })

        try {
            h.manager.exportToFile(
                out,
                ExportRequest(scope = ExportScope.SingleEntry(hiddenId), includeHidden = false),
                reauthVerified = true,
            )
            fail("Expected VaultLocked when includeHidden is false for single hidden entry")
        } catch (_: ExportException.VaultLocked) {
            assertFalse(out.exists())
        }

        val withHidden = File(tempFolder.root, "with_hidden.zip")
        assertEquals(2, h.manager.exportToFile(withHidden, ExportRequest(includeHidden = true), true).entryCount)

        val singleHidden = File(tempFolder.root, "single_hidden.zip")
        assertEquals(
            1,
            h.manager.exportToFile(
                singleHidden,
                ExportRequest(scope = ExportScope.SingleEntry(hiddenId), includeHidden = true),
                true,
            ).entryCount,
        )
    }

    @Test
    fun export_handlesInsufficientSpaceEmptySelectionAndCancellationCleanup() = runBlocking {
        val empty = newHarness()
        val out = File(tempFolder.root, "empty.zip")
        try {
            empty.manager.exportToFile(out, ExportRequest(), reauthVerified = true)
            fail("Expected EmptySelection")
        } catch (_: ExportException.EmptySelection) {
            assertFalse(out.exists())
        }

        val lowSpace = newHarness(freeSpace = 512L)
        lowSpace.repo.createEntry("Note", "Body", Mood.STEADY, CalendarDate(2026, 12, 17), emptyList())
        val lowOut = File(tempFolder.root, "low.zip")
        try {
            lowSpace.manager.exportToFile(lowOut, ExportRequest(), reauthVerified = true)
            fail("Expected InsufficientSpace")
        } catch (_: ExportException.InsufficientSpace) {
            assertFalse(lowOut.exists())
        }

        val cancelHarness = newHarness()
        cancelHarness.repo.createEntry("One", "First", Mood.GOOD, CalendarDate(2026, 12, 1), emptyList())
        cancelHarness.repo.createEntry("Two", "Second", Mood.GOOD, CalendarDate(2026, 12, 2), emptyList())
        val tempDir = File(cancelHarness.cacheDir, "export_temp").apply { mkdirs() }
        File(tempDir, "leftover.tmp").writeText("scratch")
        val cancelOut = File(tempFolder.root, "cancelled.zip")
        try {
            cancelHarness.manager.exportToFile(
                file = cancelOut,
                request = ExportRequest(),
                reauthVerified = true,
                onProgress = { progress ->
                    if (progress.stage == ExportStage.WRITING_ENTRIES && progress.processed == 1) {
                        throw CancellationException("User cancelled")
                    }
                },
            )
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            assertFalse("Partial output must be deleted on cancel", cancelOut.exists())
            assertTrue(
                "export_temp must be empty after cancel",
                !tempDir.exists() || tempDir.listFiles().isNullOrEmpty(),
            )
        }
        assertNotNull(cancelHarness.manager.suggestedFileName(ExportRequest()))
    }

    private fun readZipEntries(file: File): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        FileInputStream(file).use { fis ->
            ZipInputStream(fis).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    result[entry.name] = zis.readBytes()
                    zis.closeEntry()
                }
            }
        }
        return result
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

/**
 * Minimal PdfDocument shadow for Robolectric 4.16.1 (which does not ship native PdfDocument bindings).
 * Backed by a real Android Canvas and Bitmap so StaticLayout wrapping, pagination, and BitmapFactory
 * decoding in PdfExporter execute normally on the JVM.
 */
@Implements(PdfDocument::class)
class ShadowTestPdfDocument {
    private var activeBitmap: Bitmap? = null
    private var isClosed = false
    private val pages = mutableListOf<PdfDocument.PageInfo>()

    @Implementation
    fun __constructor__() = Unit

    @Implementation
    fun startPage(pageInfo: PdfDocument.PageInfo): PdfDocument.Page {
        check(!isClosed) { "document is closed!" }
        check(activeBitmap == null) { "current page not finished!" }
        val bmp = Bitmap.createBitmap(
            pageInfo.pageWidth.coerceAtLeast(1),
            pageInfo.pageHeight.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        activeBitmap = bmp
        val canvas = object : Canvas(bmp) {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                if (text == "VELORA") coverHasTitle = true
                super.drawText(text, x, y, paint)
            }

            override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: RectF, paint: Paint?) {
                drawnBitmaps++
                super.drawBitmap(bitmap, src, dst, paint)
            }
        }
        return ReflectionHelpers.callConstructor(
            PdfDocument.Page::class.java,
            ReflectionHelpers.ClassParameter.from(Canvas::class.java, canvas),
            ReflectionHelpers.ClassParameter.from(PdfDocument.PageInfo::class.java, pageInfo),
        )
    }

    @Implementation
    fun finishPage(page: PdfDocument.Page) {
        check(!isClosed) { "document is closed!" }
        pages.add(page.info)
        finishedPages = pages.size
        activeBitmap?.recycle()
        activeBitmap = null
    }

    @Implementation
    fun getPages(): List<PdfDocument.PageInfo> = pages.toList()

    @Implementation
    fun writeTo(out: OutputStream) {
        check(!isClosed) { "document is closed!" }
        out.write("%PDF-1.4\n% Robolectric test shadow pages=${pages.size}\n%%EOF\n".toByteArray(Charsets.US_ASCII))
    }

    @Implementation
    fun close() {
        activeBitmap?.recycle()
        activeBitmap = null
        isClosed = true
        closed = true
    }

    companion object {
        var finishedPages: Int = 0
        var drawnBitmaps: Int = 0
        var coverHasTitle: Boolean = false
        var closed: Boolean = false

        fun reset() {
            finishedPages = 0
            drawnBitmaps = 0
            coverHasTitle = false
            closed = false
        }
    }
}
