package com.ayomidade.journal.android.patterns

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.EntryEntity
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.WeekStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.ZoneId
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class PatternsRepositoryAndExclusionsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: JournalDatabase
    private lateinit var repo: JournalRepository
    private lateinit var patternsRepo: PatternsRepository
    private var nowMillis: Long = 1_780_000_000_000L

    @Before
    fun setUp() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val nb = tempFolder.newFolder("nb_${UUID.randomUUID()}")
        val ctx = object : ContextWrapper(base) {
            override fun getNoBackupFilesDir(): File = nb
        }
        db = Room.inMemoryDatabaseBuilder(ctx, JournalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = JournalRepository(db, clockMillis = { nowMillis }, ioDispatcher = Dispatchers.Unconfined)
        patternsRepo = PatternsRepository(db, ioDispatcher = Dispatchers.Unconfined, computeDispatcher = Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun sqlQueriesExcludeHiddenSealedDraftAndUnrated_whileIncludingOpenedLetters() = runBlocking {
        val today = CalendarDate(2026, 6, 20)
        // 1. Visible rated entry (included)
        val visibleId = repo.createEntry(
            title = "Visible",
            body = "Good day",
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 6, 10),
            tags = listOf("sun"),
        )
        // 2. Visible unrated entry (mood = 0 -> excluded from patterns, included in weekly review)
        val unratedId = db.entryDao().insertEntry(
            EntryEntity(
                uuid = UUID.randomUUID().toString(),
                title = "No mood",
                body = "Plain note",
                mood = 0,
                entryDate = "2026-06-11",
                createdAt = nowMillis,
                updatedAt = nowMillis,
            ),
        )
        // 3. Hidden vault entry (excluded from both)
        val hiddenId = repo.createEntry(
            title = "Secret",
            body = "Private vault note",
            mood = Mood.ROUGH,
            entryDate = CalendarDate(2026, 6, 12),
            tags = listOf("secret"),
            hidden = true,
        )
        // 4. Sealed letter (excluded from both)
        val sealedId = repo.createSealedLetter(
            title = "Sealed",
            body = "Hidden until next year",
            mood = Mood.ROUGH,
            entryDate = CalendarDate(2026, 6, 13),
            sealedUntil = CalendarDate(2027, 6, 13),
            label = "For later",
            today = today,
        )
        // 5. Opened letter (included in both)
        val openedLetterId = repo.createSealedLetter(
            title = "Opened letter",
            body = "Glad to read this",
            mood = Mood.GOOD,
            entryDate = CalendarDate(2026, 6, 14),
            sealedUntil = CalendarDate(2026, 6, 21),
            label = "June note",
            today = today,
        )
        assertTrue(repo.openLetter(openedLetterId, Mood.GOOD, openedEarly = true, openedAtMillis = nowMillis))
        // 6. Draft (lives in drafts table, never in entries)
        repo.saveDraft(
            entryId = null,
            title = "Draft note",
            body = "Unfinished",
            mood = Mood.ROUGH,
            entryDate = CalendarDate(2026, 6, 15),
            tags = listOf("draft"),
        )

        val patternRows = db.entryDao().getRatedPatternEntryRowsOnce()
        assertEquals(listOf(visibleId, openedLetterId).sorted(), patternRows.map { it.id }.sorted())
        assertFalse(patternRows.any { it.id == unratedId || it.id == hiddenId || it.id == sealedId })

        val patternTagLinks = db.entryDao().getRatedEntryTagLinksOnce()
        assertEquals(setOf("sun"), patternTagLinks.map { it.normalizedName }.toSet())

        val weeklyRows = db.entryDao().getWeeklyReviewEntryRowsOnce("2026-06-01", "2026-06-30")
        assertFalse(weeklyRows.any { it.id == hiddenId })
        assertFalse(weeklyRows.any { it.id == sealedId })
        assertTrue(weeklyRows.any { it.id == visibleId })
        assertTrue(weeklyRows.any { it.id == unratedId })
        assertTrue(weeklyRows.any { it.id == openedLetterId })
        assertEquals(3, weeklyRows.size)
    }

    @Test
    fun repositoryCachesByRevisionAndInvalidatesOnEntryMoodOrTagChange() = runBlocking {
        val today = CalendarDate(2026, 6, 20)
        val id = repo.createEntry("First", "Body", Mood.GOOD, CalendarDate(2026, 6, 1), listOf("walk"))
        val rev1 = patternsRepo.observeRevision().first()
        val first = patternsRepo.loadPatterns(rev1, today, WeekStart.MONDAY, ZoneId.of("UTC"))
        val cached = patternsRepo.loadPatterns(rev1, today, WeekStart.MONDAY, ZoneId.of("UTC"))
        assertSame(first, cached)

        // Mood change updates revision -> cache invalidates
        nowMillis += 1_000L
        repo.updateEntry(id, "First", "Body", Mood.ROUGH, CalendarDate(2026, 6, 1), listOf("walk"))
        val rev2 = patternsRepo.observeRevision().first()
        assertNotEquals(rev1, rev2)
        val afterMood = patternsRepo.loadPatterns(rev2, today, WeekStart.MONDAY, ZoneId.of("UTC"))
        assertTrue(afterMood !== first)

        // Tag change updates revision
        nowMillis += 1_000L
        repo.updateEntry(id, "First", "Body", Mood.ROUGH, CalendarDate(2026, 6, 1), listOf("walk", "rest"))
        val rev3 = patternsRepo.observeRevision().first()
        assertNotEquals(rev2, rev3)

        // Clear cache on lock drops cached instance
        patternsRepo.clearCache()
        val afterClear = patternsRepo.loadPatterns(rev3, today, WeekStart.MONDAY, ZoneId.of("UTC"))
        assertTrue(afterClear !== afterMood)
    }

    @Test
    fun hiddenPatternTypesHideCardsProperly() {
        val report = PatternsReport(
            hasEnoughData = true,
            ratedEntryCount = 25,
            ratedDistinctDays = 20,
            weekdays = WeekdayMoodPattern(
                dayStats = emptyList(),
                lightest = WeekdayMoodStat(5, 4, 4.5),
                toughest = WeekdayMoodStat(1, 4, 2.5),
                isEven = false,
                totalRatedEntries = 25,
                confidence = PatternConfidence.EARLY_SIGNAL,
            ),
        )
        assertTrue(report.hasAnyVisiblePattern(emptySet()))
        assertFalse(report.hasAnyVisiblePattern(setOf(PatternType.WEEKDAYS)))
    }
}
