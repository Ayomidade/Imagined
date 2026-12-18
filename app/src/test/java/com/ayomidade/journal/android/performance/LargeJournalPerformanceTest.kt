package com.ayomidade.journal.android.performance

import android.content.Context
import android.content.ContextWrapper
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.AttachmentEntity
import com.ayomidade.journal.android.data.local.EntryEntity
import com.ayomidade.journal.android.data.local.EntryFtsEntity
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.export.ExportFormat
import com.ayomidade.journal.android.export.ExportManager
import com.ayomidade.journal.android.export.ExportRequest
import com.ayomidade.journal.android.export.ExportScope
import com.ayomidade.journal.android.insights.InsightsRepository
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.JournalYearMonth
import com.ayomidade.journal.android.model.WeekStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
import java.time.LocalDate
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class LargeJournalPerformanceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: JournalDatabase
    private val random = SecureRandom()

    @Before
    fun setUp() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        db = JournalDatabase.buildInMemory(base)
    }

    @After
    fun tearDown() {
        runCatching { db.close() }
    }

    @Test
    fun fiveThousandEntriesAndFiveHundredAttachments_queriesAndExportStayAccurateAndBounded() = runBlocking {
        val totalEntries = 5_000
        val hiddenCount = 100
        val visibleCount = totalEntries - hiddenCount
        val baseDate = LocalDate.of(2015, 1, 1)

        val entries = ArrayList<EntryEntity>(totalEntries)
        for (i in 1..totalEntries) {
            val date = baseDate.plusDays((i % 3650).toLong()).toString()
            val isHidden = i > visibleCount
            entries.add(
                EntryEntity(
                    id = i.toLong(),
                    uuid = UUID.randomUUID().toString(),
                    title = if (isHidden) "Vault entry $i" else "Journal entry $i",
                    body = if (isHidden) "Private needle$i text" else "Reflection alpha$i steady day",
                    mood = (i % 5) + 1,
                    entryDate = date,
                    createdAt = 1_500_000_000_000L + i * 1_000L,
                    updatedAt = 1_500_000_000_000L + i * 1_000L,
                    hidden = isHidden,
                ),
            )
        }
        val ftsRows = entries.map { e ->
            EntryFtsEntity(rowId = e.id, title = e.title, body = e.body, tags = "")
        }
        val attachments = ArrayList<AttachmentEntity>(500)
        for (i in 1..500) {
            attachments.add(
                AttachmentEntity(
                    uuid = UUID.randomUUID().toString(),
                    entryId = i.toLong(),
                    type = if (i % 5 == 0) "audio" else "photo",
                    mimeType = if (i % 5 == 0) "audio/mp4" else "image/jpeg",
                    byteSize = 16_384L,
                    durationMs = if (i % 5 == 0) 30_000L else null,
                    width = if (i % 5 == 0) null else 640,
                    height = if (i % 5 == 0) null else 480,
                    sha256 = "f".repeat(64),
                    createdAt = 1_600_000_000_000L + i,
                ),
            )
        }

        db.withTransaction {
            entries.chunked(500).forEach { db.entryDao().insertEntries(it) }
            ftsRows.chunked(500).forEach { db.entryDao().upsertFtsAll(it) }
            attachments.chunked(250).forEach { db.attachmentDao().insertAll(it) }
        }

        val repo = JournalRepository(database = db, ioDispatcher = Dispatchers.Unconfined)
        val insights = InsightsRepository(database = db, ioDispatcher = Dispatchers.Unconfined)

        val startMs = System.currentTimeMillis()
        assertEquals(visibleCount, repo.countEntries())
        assertEquals(hiddenCount, repo.countHiddenEntries())

        val month = repo.getMonthSummaries(JournalYearMonth(2020, 6))
        assertTrue(month.isNotEmpty())

        val page = repo.searchFiltered("", pageSize = 40)
        assertEquals(40, page.items.size)
        assertEquals(visibleCount, page.totalCount)
        assertTrue(page.items.none { it.hidden })

        val hiddenSearch = repo.searchFiltered("needle4950")
        assertTrue(hiddenSearch.items.isEmpty())

        val insightsData = insights.loadInsights(CalendarDate(2026, 12, 18), WeekStart.MONDAY)
        assertEquals(visibleCount, insightsData.allTimeCount)
        val queryElapsedMs = System.currentTimeMillis() - startMs
        assertTrue("Queries took too long: ${queryElapsedMs}ms", queryElapsedMs < 30_000L)

        // Streamed Markdown export of all 4,900 visible entries (missing files written as placeholders).
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val noBackup = tempFolder.newFolder("nb_perf")
        val cache = tempFolder.newFolder("c_perf")
        val wrapped = object : ContextWrapper(baseContext) {
            override fun getNoBackupFilesDir(): File = noBackup
            override fun getCacheDir(): File = cache
            override fun getApplicationContext(): Context = this
        }
        val secret = ByteArray(32).also(random::nextBytes)
        val mediaStore = MediaStore(
            context = wrapped,
            keyManager = MediaKeyManager(
                context = wrapped,
                wrapKey = { p, a -> wrapAes(secret, p, a) },
                unwrapKey = { p, a -> unwrapAes(secret, p, a) },
            ),
            freeSpaceProvider = { 1024L * 1024L * 1024L },
        )
        val exportManager = ExportManager(
            context = wrapped,
            database = db,
            mediaStore = mediaStore,
            isVaultUnlocked = { false },
            todayProvider = { CalendarDate(2026, 12, 18) },
            ioDispatcher = Dispatchers.Unconfined,
            freeSpaceProvider = { 1024L * 1024L * 1024L },
        )
        val outZip = File(tempFolder.root, "perf_5000.zip")
        val exportStartMs = System.currentTimeMillis()
        val outcome = exportManager.exportToFile(
            file = outZip,
            request = ExportRequest(scope = ExportScope.All, format = ExportFormat.MARKDOWN, includeHidden = false),
            reauthVerified = true,
        )
        val exportElapsedMs = System.currentTimeMillis() - exportStartMs
        assertEquals(visibleCount, outcome.entryCount)
        assertTrue(outZip.exists() && outZip.length() > 100_000L)
        assertTrue("Export took too long: ${exportElapsedMs}ms", exportElapsedMs < 60_000L)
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
