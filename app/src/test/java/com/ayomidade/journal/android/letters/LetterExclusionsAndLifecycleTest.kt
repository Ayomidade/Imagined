package com.ayomidade.journal.android.letters

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.AttachmentEntity
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.insights.InsightsRepository
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.model.AttachmentState
import com.ayomidade.journal.android.model.AttachmentType
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.JournalYearMonth
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.SearchFilters
import com.ayomidade.journal.android.model.WeekStart
import kotlinx.coroutines.Dispatchers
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
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class LetterExclusionsAndLifecycleTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: JournalDatabase
    private lateinit var repo: JournalRepository
    private lateinit var attachmentRepo: AttachmentRepository
    private lateinit var insightsRepo: InsightsRepository
    private var nowMillis: Long = 1_765_000_000_000L
    private var lettersChangedCount = 0

    @Before
    fun setUp() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val noBackup = tempFolder.newFolder("noBackup_${UUID.randomUUID()}")
        val cache = tempFolder.newFolder("cache_${UUID.randomUUID()}")
        val ctx = object : ContextWrapper(base) {
            override fun getNoBackupFilesDir(): File = noBackup
            override fun getCacheDir(): File = cache
        }
        db = Room.inMemoryDatabaseBuilder(ctx, JournalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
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
        val mediaStore = MediaStore(ctx, keyManager)
        val bitmapCache = MediaBitmapCache(mediaStore)
        attachmentRepo = AttachmentRepository(ctx, db, mediaStore, bitmapCache, Dispatchers.Unconfined) { nowMillis }
        repo = JournalRepository(
            database = db,
            clockMillis = { nowMillis },
            onLettersChanged = { lettersChangedCount++ },
            ioDispatcher = Dispatchers.Unconfined,
        )
        insightsRepo = InsightsRepository(db, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun sealedLetterExcludedEverywhere_andRestoredAfterOpening() = runBlocking {
        val today = CalendarDate(2026, 12, 18)
        val lastYear = CalendarDate(2025, 12, 18)

        // Seed a normal entry so counts/insights are non-zero.
        val normalId = repo.createEntry(
            title = "Normal entry",
            body = "Visible daily note with sunshine keyword",
            mood = Mood.GOOD,
            entryDate = today,
            tags = listOf("Daily"),
        )
        assertTrue(normalId > 0L)

        // Seed a letter draft with draft media under NEW_LETTER_KEY (-2).
        repo.saveLetterDraft(
            title = "SecretDraftTitle",
            body = "SecretDraftBody",
            mood = Mood.BRIGHT,
            entryDate = today,
        )
        db.attachmentDao().insert(
            AttachmentEntity(
                uuid = UUID.randomUUID().toString(),
                entryId = null,
                draftKey = Draft.NEW_LETTER_KEY,
                type = AttachmentType.PHOTO.storageValue,
                mimeType = "image/jpeg",
                byteSize = 10_000L,
                durationMs = null,
                width = 100,
                height = 100,
                sha256 = "b".repeat(64),
                createdAt = nowMillis,
                state = AttachmentState.ACTIVE.storageValue,
            ),
        )
        // Letter draft must not surface in normal latest-draft recovery or storage stats.
        assertNull(repo.observeLatestDraft().first())
        val statsWithDraft = attachmentRepo.observeStorageStats().first()
        assertEquals(0, statsWithDraft.attachmentCount)
        assertEquals(0L, statsWithDraft.totalBytes)

        // Create and seal a letter dated 1 year ago (so On This Day would match if not excluded).
        val letterId = repo.createSealedLetter(
            title = "SecretLetterTitle",
            body = "SecretLetterBody uniquecometword",
            mood = Mood.ROUGH,
            entryDate = lastYear,
            sealedUntil = today.plusDays(30),
            label = "For next month",
            tags = listOf("SecretTag"),
            today = today,
        )
        assertTrue(lettersChangedCount >= 1)

        // 1. Timeline & entry counts exclude unopened letter.
        assertEquals(listOf("Normal entry"), repo.observeEntries().first().map { it.title })
        assertEquals(1, repo.countEntries())
        assertEquals(1, repo.observeEntryCount().first())

        // 2. Pinned, vault move, and normal update blocked for unopened letters.
        assertNull(repo.togglePin(letterId).takeUnless { it == com.ayomidade.journal.android.model.PinToggleResult.NotFound })
        assertFalse(repo.setPinnedAt(letterId, nowMillis))
        assertFalse(repo.setEntryHidden(letterId, true))
        repo.updateEntry(letterId, "Tampered", "Tampered", Mood.BRIGHT, lastYear, listOf("Tampered"))
        assertEquals("SecretLetterTitle", repo.getEntry(letterId)!!.title)

        // 3. Calendar excludes unopened letter.
        assertTrue(repo.observeMonthSummaries(JournalYearMonth(2025, 12)).first().isEmpty())

        // 4. Search and FTS exclude unopened letter.
        assertTrue(repo.searchEntries("uniquecometword").isEmpty())
        assertTrue(repo.searchEntries("SecretLetterTitle").isEmpty())
        assertTrue(repo.searchFiltered("uniquecometword", SearchFilters()).items.isEmpty())

        // 5. Tags & tag counts exclude unopened letter's tag.
        val tagsWithCounts = repo.observeTagsWithCounts().first()
        assertEquals(listOf("Daily"), tagsWithCounts.map { it.name })
        assertFalse(repo.observeAllTagNames().first().contains("SecretTag"))

        // 6. On this day excludes unopened letter.
        assertTrue(repo.observeOnThisDay(today).first().isEmpty())

        // 7. Insights and streaks exclude unopened letter.
        val insights = insightsRepo.loadInsights(today, WeekStart.MONDAY)
        assertEquals(1, insights.allTimeCount)
        assertEquals(1, insights.streaks.current)

        // 8. Storage stats exclude media attached to unopened letter.
        val statsWithSealed = attachmentRepo.observeStorageStats().first()
        assertEquals(0, statsWithSealed.attachmentCount)
        assertEquals(0L, statsWithSealed.totalBytes)

        // 9. Postpone cannot shorten open date, only extend strictly later.
        assertFalse(repo.postponeLetter(letterId, today.plusDays(10), today = today))
        assertFalse(repo.postponeLetter(letterId, today.plusDays(30), today = today))
        assertTrue(repo.postponeLetter(letterId, today.plusDays(60), today = today))
        assertEquals(today.plusDays(60), repo.getEntry(letterId)!!.sealedUntil)

        // 10. Dedicated letter summary returns only metadata (no title/body/mood/tags).
        val summaries = repo.observeLetterSummaries().first()
        assertEquals(1, summaries.size)
        assertEquals("For next month", summaries.first().label)
        assertNull(summaries.first().openedAt)

        // 11. Opening the letter restores it to timeline, search/FTS, calendar, tags, insights, storage.
        assertTrue(repo.openLetter(letterId, moodNow = Mood.BRIGHT, openedEarly = false, openedAtMillis = nowMillis))
        val opened = repo.getEntry(letterId)!!
        assertNotNull(opened.openedAt)
        assertEquals(Mood.BRIGHT, opened.moodNow)
        assertFalse(opened.openedEarly)

        assertEquals(2, repo.countEntries())
        assertEquals(1, repo.searchEntries("uniquecometword").size)
        assertEquals(1, repo.observeMonthSummaries(JournalYearMonth(2025, 12)).first().size)
        assertTrue(repo.observeAllTagNames().first().contains("SecretTag"))
        assertEquals(1, repo.observeOnThisDay(today).first().size)
        assertEquals(2, insightsRepo.loadInsights(today, WeekStart.MONDAY).allTimeCount)
        assertEquals(1, attachmentRepo.observeStorageStats().first().attachmentCount)

        // 12. Permanent delete removes letter, FTS row, and attachments.
        assertTrue(repo.deleteLetter(letterId))
        assertNull(repo.getEntry(letterId))
        assertTrue(repo.searchEntries("uniquecometword").isEmpty())
        assertEquals(0, attachmentRepo.observeStorageStats().first().attachmentCount)
    }

    @Test
    fun rebuildFtsIndexNeverIndexesUnopenedLetters() = runBlocking {
        val today = CalendarDate(2026, 12, 18)
        repo.createSealedLetter(
            title = "HiddenFTS",
            body = "neverindexthisphrase",
            mood = Mood.STEADY,
            entryDate = today,
            sealedUntil = today.plusDays(7),
            label = null,
            today = today,
        )
        repo.rebuildFtsIndex()
        assertTrue(repo.searchEntries("neverindexthisphrase").isEmpty())
    }
}
