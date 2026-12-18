package com.ayomidade.journal.android.search

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.backup.BackupData
import com.ayomidade.journal.android.backup.BackupDatabaseApplier
import com.ayomidade.journal.android.backup.BackupEntry
import com.ayomidade.journal.android.backup.BackupEntryTag
import com.ayomidade.journal.android.backup.BackupTag
import com.ayomidade.journal.android.data.local.EntryEntity
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.backup.RestoreMode
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.SearchFilters
import com.ayomidade.journal.android.model.TagRenameResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class DiacriticSearchTest {

    private lateinit var database: JournalDatabase
    private lateinit var repository: JournalRepository
    private var now = 1_760_000_000_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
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
    fun search_ignoresYorubaIgboAndHausaDiacriticsAndCaseWhilePreservingDisplayText() = runBlocking {
        val yoId = repository.createEntry(
            title = "Ìrìn sí ọdọ̀ ẹbí",
            body = "Mo ṣe oúnjẹ alẹ́.",
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 12, 1),
            tags = listOf("Ẹbí"),
        )
        val igId = repository.createEntry(
            title = "Ụlọ̀ ọma",
            body = "Ọṅụ na ịhụnanya.",
            mood = Mood.GOOD,
            entryDate = CalendarDate(2026, 12, 2),
            tags = listOf("Ezinụlọ"),
        )
        val haId = repository.createEntry(
            title = "Ziyara",
            body = "Ɓaba ya gyara ɗaki a ƙasa tare da ƴaƴa.",
            mood = Mood.STEADY,
            entryDate = CalendarDate(2026, 12, 3),
            tags = listOf("Gida"),
        )

        assertEquals(listOf(yoId), repository.searchEntries("se").map { it.id })
        assertEquals(listOf(yoId), repository.searchEntries("SE").map { it.id })
        assertEquals(listOf(yoId), repository.searchEntries("odo").map { it.id })
        assertEquals(listOf(yoId), repository.searchEntries("O\u0323DO\u0323").map { it.id })
        assertEquals(listOf(yoId), repository.searchEntries("ebi").map { it.id })

        assertEquals(listOf(igId), repository.searchEntries("ulo").map { it.id })
        assertEquals(listOf(igId), repository.searchEntries("onu").map { it.id })
        assertEquals(listOf(igId), repository.searchEntries("ezinulo").map { it.id })

        assertEquals(listOf(haId), repository.searchEntries("baba").map { it.id })
        assertEquals(listOf(haId), repository.searchEntries("daki").map { it.id })
        assertEquals(listOf(haId), repository.searchEntries("kasa").map { it.id })
        assertEquals(listOf(haId), repository.searchEntries("yaya").map { it.id })

        val stored = repository.searchEntries("se").first()
        assertEquals("Ìrìn sí ọdọ̀ ẹbí", stored.title)
        assertEquals("Mo ṣe oúnjẹ alẹ́.", stored.body)
    }

    @Test
    fun snippet_highlightsComposedAndDecomposedDiacriticsWithoutSplittingMarks() {
        val composed = "Mo ṣe oúnjẹ ní ọdọ̀."
        val seRanges = SearchSnippet.findMatchRanges(composed, listOf("se"))
        assertEquals(listOf(3..4), seRanges)
        assertEquals("ṣe", composed.substring(seRanges.first()))

        val decomposed = "Mo o\u0323\u0301do\u0323"
        val odoRanges = SearchSnippet.findMatchRanges(decomposed, listOf("odo"))
        assertEquals(1, odoRanges.size)
        assertEquals("o\u0323\u0301do\u0323", decomposed.substring(odoRanges.first()))
    }

    @Test
    fun tags_andBackupRestore_treatDiacriticsConsistently() = runBlocking {
        val e1 = repository.createEntry("A", "Body", Mood.GOOD, CalendarDate(2026, 12, 1), listOf("ẹbí"))
        val e2 = repository.createEntry("B", "Body", Mood.GOOD, CalendarDate(2026, 12, 2), listOf("ebi"))
        val e3 = repository.createEntry("C", "Body", Mood.GOOD, CalendarDate(2026, 12, 3), listOf("work"))

        val tags = database.entryDao().getAllTagsOnce()
        assertEquals(2, tags.size)
        val ebiTag = tags.first { it.normalizedName == "ebi" }
        val workTag = tags.first { it.normalizedName == "work" }
        assertEquals("ebi", ebiTag.normalizedName)

        val filtered = repository.searchFiltered("", SearchFilters(normalizedTags = setOf("ẸBÍ")))
        assertEquals(setOf(e1, e2), filtered.items.map { it.id }.toSet())

        val renameResult = repository.renameTag(workTag.id, "ẸBÍ")
        assertTrue("Expected conflict renaming work -> ẸBÍ, got $renameResult", renameResult is TagRenameResult.Conflict)

        // Backup replaceAll deduplicates colliding tags and rebuilds folded FTS.
        val applier = BackupDatabaseApplier(
            database.entryDao(),
            database.draftDao(),
            database.attachmentDao(),
            database.templateDao(),
        )
        val entryUuid = UUID.randomUUID().toString()
        val tagUuid1 = UUID.randomUUID().toString()
        val tagUuid2 = UUID.randomUUID().toString()
        val backupData = BackupData(
            entries = listOf(
                BackupEntry(
                    uuid = entryUuid,
                    title = "Ṣe dáadáa",
                    body = "Ní ọdọ̀ ẹbí",
                    mood = 4,
                    entryDate = "2026-12-15",
                    createdAt = now,
                    updatedAt = now,
                ),
            ),
            tags = listOf(
                BackupTag(uuid = tagUuid1, name = "ẹbí"),
                BackupTag(uuid = tagUuid2, name = "ebi"),
            ),
            entryTags = listOf(
                BackupEntryTag(entryUuid = entryUuid, tagUuid = tagUuid1),
                BackupEntryTag(entryUuid = entryUuid, tagUuid = tagUuid2),
            ),
        )
        val result = applier.replaceAll(backupData, emptyList())
        applier.rebuildAndVerifyFts()
        assertEquals(RestoreMode.REPLACE, result.mode)
        assertEquals(1, result.totalTags)
        assertEquals(1, database.entryDao().getAllTagsOnce().size)
        assertEquals(1, repository.searchEntries("se").size)
        assertEquals(1, repository.searchEntries("odo").size)

        // Hidden entry and unopened sealed letter remain excluded.
        database.entryDao().insertEntry(
            EntryEntity(
                uuid = UUID.randomUUID().toString(),
                title = "Ṣe vaultsecret",
                body = "hiddenọdọ",
                mood = 3,
                entryDate = "2026-12-16",
                createdAt = now,
                updatedAt = now,
                hidden = true,
            ),
        )
        database.entryDao().insertEntry(
            EntryEntity(
                uuid = UUID.randomUUID().toString(),
                title = "Ṣe lettersecret",
                body = "sealedọdọ",
                mood = 4,
                entryDate = "2026-12-17",
                createdAt = now,
                updatedAt = now,
                kind = "LETTER",
                sealedUntil = "2027-12-17",
                sealedAt = now,
                openedAt = null,
            ),
        )
        applier.rebuildAndVerifyFts()
        assertTrue(repository.searchEntries("vaultsecret").isEmpty())
        assertTrue(repository.searchEntries("lettersecret").isEmpty())
    }
}
