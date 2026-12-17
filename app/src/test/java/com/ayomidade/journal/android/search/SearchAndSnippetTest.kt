package com.ayomidade.journal.android.search

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.AttachmentEntity
import com.ayomidade.journal.android.data.local.EntryEntity
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.SearchCursor
import com.ayomidade.journal.android.model.SearchFilters
import com.ayomidade.journal.android.model.SearchSort
import com.ayomidade.journal.android.model.TagMatchMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class SearchAndSnippetTest {

    private lateinit var database: JournalDatabase
    private lateinit var repository: JournalRepository
    private var now = 1_750_000_000_000L

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = JournalDatabase.buildInMemory(context)
        repository = JournalRepository(
            database = database,
            clockMillis = { now.also { now += 1_000L } },
            ioDispatcher = Dispatchers.Unconfined,
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun sanitization_punctuationOnlyReturnsEmptyAndOperatorsDoNotCrash() = runBlocking {
        repository.createEntry("Morning coffee", "Quiet start", Mood.GOOD, CalendarDate(2026, 12, 10), listOf("Routine"))

        val punctuation = repository.searchFiltered(rawQuery = "\"\" * - ()")
        assertTrue(punctuation.items.isEmpty())
        assertEquals(0, punctuation.totalCount)
        assertNull(punctuation.nextCursor)

        val operators = repository.searchFiltered(rawQuery = "OR NOT AND \"coffee\" (quiet)*")
        assertTrue(operators.items.isEmpty())

        val quotedWord = repository.searchFiltered(rawQuery = "\"coffee\"")
        assertEquals(1, quotedWord.items.size)
        assertEquals(1, quotedWord.totalCount)
    }

    @Test
    fun fts_matchesTitleBodyAndTagPrefixes() = runBlocking {
        val e1 = repository.createEntry("Lantern festival", "Walked past the park.", Mood.BRIGHT, CalendarDate(2026, 12, 1), listOf("Family"))
        val e2 = repository.createEntry("Simple note", "Baked sourdough bread.", Mood.GOOD, CalendarDate(2026, 12, 2), listOf("Kitchen"))
        val e3 = repository.createEntry("Quiet dusk", "Nothing much happened.", Mood.STEADY, CalendarDate(2026, 12, 3), listOf("Stargazing"))

        assertEquals(listOf(e1), repository.searchFiltered("lant").items.map { it.id })
        assertEquals(listOf(e2), repository.searchFiltered("sourdough").items.map { it.id })
        assertEquals(listOf(e3), repository.searchFiltered("starga").items.map { it.id })
    }

    @Test
    fun filters_workIndividuallyAndCombinedAndIgnorePendingDeleteAttachments() = runBlocking {
        val e1 = repository.createEntry("Trail hike", "Pine trees", Mood.BRIGHT, CalendarDate(2026, 12, 1), listOf("Nature", "Health"))
        val e2 = repository.createEntry("Rainy desk", "Long meeting", Mood.LOW, CalendarDate(2026, 12, 5), listOf("Work", "Health"))
        val e3 = repository.createEntry("Voice memo", "Short reflection", Mood.STEADY, CalendarDate(2026, 12, 10), listOf("Work"))
        val e4 = repository.createEntry("Deleted photo", "Removed snap", Mood.GOOD, CalendarDate(2026, 12, 15), listOf("Nature"))

        val dao = database.attachmentDao()
        dao.insert(
            AttachmentEntity(
                entryId = e1,
                type = "photo",
                mimeType = "image/jpeg",
                byteSize = 1000L,
                width = 400,
                height = 300,
                sha256 = "a".repeat(64),
                createdAt = 100L,
                state = "ACTIVE",
            ),
        )
        dao.insert(
            AttachmentEntity(
                entryId = e3,
                type = "audio",
                mimeType = "audio/mp4",
                byteSize = 2000L,
                durationMs = 5_000L,
                sha256 = "b".repeat(64),
                createdAt = 200L,
                state = "ACTIVE",
            ),
        )
        dao.insert(
            AttachmentEntity(
                entryId = e1,
                type = "audio",
                mimeType = "audio/mp4",
                byteSize = 1500L,
                durationMs = 3_000L,
                sha256 = "c".repeat(64),
                createdAt = 250L,
                state = "ACTIVE",
            ),
        )
        dao.insert(
            AttachmentEntity(
                entryId = e4,
                type = "photo",
                mimeType = "image/jpeg",
                byteSize = 1200L,
                width = 400,
                height = 300,
                sha256 = "d".repeat(64),
                createdAt = 300L,
                state = "PENDING_DELETE",
                pendingDeleteAt = 350L,
            ),
        )

        // Single tag
        val nature = repository.searchFiltered("", SearchFilters(normalizedTags = setOf("nature")))
        assertEquals(listOf(e4, e1), nature.items.map { it.id })

        // ANY vs ALL tags
        val any = repository.searchFiltered(
            "",
            SearchFilters(normalizedTags = setOf("nature", "work"), tagMatchMode = TagMatchMode.ANY),
        )
        assertEquals(setOf(e1, e2, e3, e4), any.items.map { it.id }.toSet())

        val all = repository.searchFiltered(
            "",
            SearchFilters(normalizedTags = setOf("work", "health"), tagMatchMode = TagMatchMode.ALL),
        )
        assertEquals(listOf(e2), all.items.map { it.id })

        // Mood range: min only, max only, min + max
        assertEquals(
            setOf(e1, e4),
            repository.searchFiltered("", SearchFilters(minMood = 4)).items.map { it.id }.toSet(),
        )
        assertEquals(
            listOf(e2),
            repository.searchFiltered("", SearchFilters(maxMood = 2)).items.map { it.id },
        )
        assertEquals(
            setOf(e3, e4),
            repository.searchFiltered("", SearchFilters(minMood = 3, maxMood = 4)).items.map { it.id }.toSet(),
        )

        // Date range
        assertEquals(
            listOf(e3, e2),
            repository.searchFiltered(
                "",
                SearchFilters(startDate = CalendarDate(2026, 12, 5), endDate = CalendarDate(2026, 12, 10)),
            ).items.map { it.id },
        )

        // Media filters (PENDING_DELETE ignored)
        val photos = repository.searchFiltered("", SearchFilters(hasPhotos = true))
        assertEquals(listOf(e1), photos.items.map { it.id })
        assertEquals(1, photos.attachmentCounts[e1]?.photoCount)

        val audio = repository.searchFiltered("", SearchFilters(hasVoiceNotes = true))
        assertEquals(listOf(e3, e1), audio.items.map { it.id })

        // Combined: query + tag + mood + date + media
        val combined = repository.searchFiltered(
            rawQuery = "pine",
            filters = SearchFilters(
                normalizedTags = setOf("nature"),
                minMood = 4,
                maxMood = 5,
                startDate = CalendarDate(2026, 12, 1),
                endDate = CalendarDate(2026, 12, 3),
                hasPhotos = true,
                hasVoiceNotes = true,
            ),
        )
        assertEquals(listOf(e1), combined.items.map { it.id })
        assertEquals(1, combined.totalCount)
    }

    @Test
    fun keysetPagination_matchesFullOrderWithTiedDatesAndTimestamps() = runBlocking {
        // Insert 15 entries including 5 with identical entryDate and createdAt to test id tie-breaking.
        val sameDay = "2026-12-10"
        val sameTimestamp = 1_750_000_500_000L
        val entities = mutableListOf<EntryEntity>()
        for (i in 1..5) {
            entities.add(
                EntryEntity(
                    uuid = UUID.randomUUID().toString(),
                    title = "Early $i",
                    body = "Match token",
                    mood = 3,
                    entryDate = CalendarDate(2026, 12, i).toIsoString(),
                    createdAt = 1_750_000_000_000L + i * 100L,
                    updatedAt = 1_750_000_000_000L + i * 100L,
                ),
            )
        }
        for (i in 1..5) {
            entities.add(
                EntryEntity(
                    uuid = UUID.randomUUID().toString(),
                    title = "Tied $i",
                    body = "Match token",
                    mood = 4,
                    entryDate = sameDay,
                    createdAt = sameTimestamp,
                    updatedAt = sameTimestamp,
                ),
            )
        }
        for (i in 11..15) {
            entities.add(
                EntryEntity(
                    uuid = UUID.randomUUID().toString(),
                    title = "Late $i",
                    body = "Match token",
                    mood = 5,
                    entryDate = CalendarDate(2026, 12, i).toIsoString(),
                    createdAt = 1_750_001_000_000L + i * 100L,
                    updatedAt = 1_750_001_000_000L + i * 100L,
                ),
            )
        }
        database.entryDao().insertEntries(entities)
        repository.rebuildFtsIndex()

        for (sort in listOf(SearchSort.NEWEST, SearchSort.OLDEST)) {
            val allInOne = repository.searchFiltered(
                rawQuery = "match",
                sort = sort,
                pageSize = 50,
            )
            assertEquals(15, allInOne.items.size)
            assertEquals(15, allInOne.totalCount)
            assertNull(allInOne.nextCursor)

            val collected = mutableListOf<JournalEntry>()
            var cursor: SearchCursor? = null
            var pageIndex = 0
            while (true) {
                val page = repository.searchFiltered(
                    rawQuery = "match",
                    sort = sort,
                    cursor = cursor,
                    pageSize = 4,
                    includeTotalCount = (pageIndex == 0),
                )
                if (pageIndex == 0) {
                    assertEquals(15, page.totalCount)
                    assertNotNull(page.nextCursor)
                } else {
                    assertNull(page.totalCount)
                }
                collected.addAll(page.items)
                cursor = page.nextCursor
                pageIndex++
                if (cursor == null) break
            }

            assertEquals(4, pageIndex)
            assertEquals(15, collected.size)
            assertEquals(allInOne.items.map { it.id }, collected.map { it.id })
        }

        // Verify NEWEST and OLDEST are strict reverses of each other.
        val newest = repository.searchFiltered("match", sort = SearchSort.NEWEST, pageSize = 50).items.map { it.id }
        val oldest = repository.searchFiltered("match", sort = SearchSort.OLDEST, pageSize = 50).items.map { it.id }
        assertEquals(newest.reversed(), oldest)
    }

    @Test
    fun searchSnippet_highlightsWordPrefixesAndCentersLongBodies() {
        val text = "Sunlight warmed the sunroom; running is not sun."
        val ranges = SearchSnippet.findMatchRanges(text, listOf("sun", "sunl"))
        // "Sunl" merges "sun" and "sunl" (0..3), "sun" in sunroom (20..22), "sun" at end (44..46).
        assertEquals(listOf("Sunl", "sun", "sun"), ranges.map { text.substring(it) })

        // Mid-word does not match.
        val midWord = SearchSnippet.findMatchRanges("returning home", listOf("turn"))
        assertTrue(midWord.isEmpty())

        // Short body unchanged.
        val shortSnippet = SearchSnippet.buildBodySnippet("Line one\n\nLine two", listOf("two"), maxLength = 100)
        assertEquals("Line one Line two", shortSnippet.text)
        assertEquals(listOf("two"), shortSnippet.ranges.map { shortSnippet.text.substring(it) })

        // Long body centers near earliest match with ellipsis on both sides.
        val prefix = "alpha beta gamma delta ".repeat(10)
        val suffix = "omega sigma theta lambda ".repeat(10)
        val longBody = prefix + "telescope" + " " + suffix
        val longSnippet = SearchSnippet.buildBodySnippet(longBody, listOf("tele"), maxLength = 100)
        assertTrue(longSnippet.text.startsWith("..."))
        assertTrue(longSnippet.text.endsWith("..."))
        assertTrue(longSnippet.text.contains("telescope"))
        assertEquals(listOf("tele"), longSnippet.ranges.map { longSnippet.text.substring(it) })

        // No match in body returns start of body.
        val noMatch = SearchSnippet.buildBodySnippet(longBody, listOf("missing"), maxLength = 80)
        assertTrue(noMatch.text.startsWith("alpha"))
        assertTrue(noMatch.text.endsWith("..."))
        assertTrue(noMatch.ranges.isEmpty())
    }
}
