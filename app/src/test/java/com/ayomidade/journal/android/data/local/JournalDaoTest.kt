package com.ayomidade.journal.android.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.model.AttachmentType
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.Mood
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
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
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class JournalDaoTest {

    private lateinit var database: JournalDatabase
    private lateinit var repository: JournalRepository
    private val clock = AtomicLong(1_700_000_000_000L)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = JournalDatabase.buildInMemory(context)
        repository = JournalRepository(database, clockMillis = { clock.addAndGet(1_000L) })
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun entriesTable_hasIndexesOnEntryDateAndMood() {
        val indexedColumns = mutableSetOf<String>()
        database.openHelper.readableDatabase.query("PRAGMA index_list('entries')").use { listCursor ->
            while (listCursor.moveToNext()) {
                val indexName = listCursor.getString(listCursor.getColumnIndexOrThrow("name"))
                database.openHelper.readableDatabase.query("PRAGMA index_info('$indexName')").use { infoCursor ->
                    while (infoCursor.moveToNext()) {
                        indexedColumns.add(infoCursor.getString(infoCursor.getColumnIndexOrThrow("name")))
                    }
                }
            }
        }
        assertTrue("Expected index on entryDate", "entryDate" in indexedColumns)
        assertTrue("Expected index on mood", "mood" in indexedColumns)
    }

    @Test
    fun observeEntries_ordersNewestEntryDateThenCreatedAtDescending() = runTest {
        val older = repository.createEntry(
            title = "Earlier day",
            body = "First",
            mood = Mood.STEADY,
            entryDate = CalendarDate(2026, 12, 15),
            tags = emptyList(),
        )
        val sameDayFirst = repository.createEntry(
            title = "Morning",
            body = "Coffee",
            mood = Mood.GOOD,
            entryDate = CalendarDate(2026, 12, 17),
            tags = emptyList(),
        )
        val sameDaySecond = repository.createEntry(
            title = "Evening",
            body = "Walk",
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 12, 17),
            tags = emptyList(),
        )

        val entries = repository.observeEntries().first()
        assertEquals(listOf(sameDaySecond, sameDayFirst, older), entries.map { it.id })
        assertEquals(CalendarDate(2026, 12, 15), entries.last().entryDate)
    }

    @Test
    fun tags_deduplicateCaseInsensitivelyAndReuseAcrossEntries() = runTest {
        val firstId = repository.createEntry(
            title = "Walk",
            body = "By the river",
            mood = Mood.GOOD,
            entryDate = CalendarDate(2026, 12, 16),
            tags = listOf("Gratitude", "gratitude", "Outdoors"),
        )
        val secondId = repository.createEntry(
            title = "Park",
            body = "Sunny bench",
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 12, 17),
            tags = listOf("outdoors"),
        )

        val first = repository.getEntry(firstId)!!
        val second = repository.getEntry(secondId)!!
        assertEquals(listOf("Gratitude", "Outdoors"), first.tags)
        assertEquals(listOf("Outdoors"), second.tags)
        assertEquals(listOf("Gratitude", "Outdoors"), repository.observeAllTagNames().first())
    }

    @Test
    fun fts_staysInSyncAcrossCreateUpdateDeleteAndRestore() = runTest {
        val id = repository.createEntry(
            title = "Rainy Sunday",
            body = "Brewed ginger tea and read a quiet novel.",
            mood = Mood.STEADY,
            entryDate = CalendarDate(2026, 12, 14),
            tags = listOf("Reflection", "Cozy"),
        )

        // Matches title, body, prefix, and tag name.
        assertEquals(listOf(id), repository.searchEntries("rainy").map { it.id })
        assertEquals(listOf(id), repository.searchEntries("ginger").map { it.id })
        assertEquals(listOf(id), repository.searchEntries("nov").map { it.id })
        assertEquals(listOf(id), repository.searchEntries("reflection").map { it.id })

        // Special FTS operators are safely stripped without throwing.
        assertTrue(repository.searchEntries("\"\" * - ()").isEmpty())

        // Update replaces old tokens and indexes new ones.
        repository.updateEntry(
            entryId = id,
            title = "Sunny Monday",
            body = "Started the morning with a run.",
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 12, 15),
            tags = listOf("Running"),
        )
        assertTrue(repository.searchEntries("ginger").isEmpty())
        assertTrue(repository.searchEntries("reflection").isEmpty())
        assertEquals(listOf(id), repository.searchEntries("sunny").map { it.id })
        assertEquals(listOf(id), repository.searchEntries("running").map { it.id })

        // Delete removes from FTS and returns an undo snapshot.
        val snapshot = repository.deleteEntry(id)
        assertNotNull(snapshot)
        assertNull(repository.getEntry(id))
        assertTrue(repository.searchEntries("sunny").isEmpty())

        // Restore brings back original id, tags, and FTS row.
        val restoredId = repository.restoreEntry(snapshot!!)
        assertEquals(id, restoredId)
        assertEquals(listOf("Running"), repository.getEntry(id)!!.tags)
        assertEquals(listOf(id), repository.searchEntries("running").map { it.id })

        // Rebuild recovers FTS if cleared externally.
        database.entryDao().clearAllFts()
        assertTrue(repository.searchEntries("sunny").isEmpty())
        repository.rebuildFtsIndex()
        assertEquals(listOf(id), repository.searchEntries("sunny").map { it.id })
    }

    @Test
    fun drafts_supportNewAndEditDraftsIndependently() = runTest {
        val entryId = repository.createEntry(
            title = "Saved entry",
            body = "Original body",
            mood = Mood.GOOD,
            entryDate = CalendarDate(2026, 12, 17),
            tags = listOf("Daily"),
        )

        repository.saveDraft(
            entryId = null,
            title = "New draft",
            body = "Half written",
            mood = Mood.LOW,
            entryDate = CalendarDate(2026, 12, 17),
            tags = listOf("Late night"),
        )
        repository.saveDraft(
            entryId = entryId,
            title = "Saved entry edited",
            body = "Updated body",
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 12, 17),
            tags = listOf("Daily", "Work"),
        )

        val newDraft = repository.getDraft(null)
        val editDraft = repository.getDraft(entryId)
        assertNotNull(newDraft)
        assertNotNull(editDraft)
        assertEquals(Draft.NEW_ENTRY_KEY, newDraft!!.key)
        assertEquals(listOf("Late night"), newDraft.tags)
        assertEquals(entryId, editDraft!!.entryId)
        assertEquals(listOf("Daily", "Work"), editDraft.tags)

        // Latest draft is the most recently saved one.
        assertEquals(editDraft.key, repository.observeLatestDraft().first()!!.key)

        // Creating an entry clears the new-entry draft but preserves unrelated edit drafts.
        repository.createEntry(
            title = "Finalized",
            body = "Done",
            mood = Mood.STEADY,
            entryDate = CalendarDate(2026, 12, 17),
            tags = emptyList(),
        )
        assertNull(repository.getDraft(null))
        assertNotNull(repository.getDraft(entryId))

        // Updating the entry clears its edit draft.
        repository.updateEntry(
            entryId = entryId,
            title = "Saved entry edited",
            body = "Updated body",
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 12, 17),
            tags = listOf("Daily"),
        )
        assertNull(repository.getDraft(entryId))
    }

    @Test
    fun attachments_surviveEntryUpdateAndSupportPendingDeleteUndo() = runTest {
        val entryId = repository.createEntry(
            title = "With media",
            body = "Schema v3 attachment lifecycle test",
            mood = Mood.GOOD,
            entryDate = CalendarDate(2026, 12, 17),
            tags = emptyList(),
        )
        val attachmentDao = database.attachmentDao()
        val photoUuid = "11111111-1111-4111-8111-111111111111"
        val audioUuid = "22222222-2222-4222-8222-222222222222"
        attachmentDao.insert(
            AttachmentEntity(
                uuid = photoUuid,
                entryId = entryId,
                type = AttachmentType.PHOTO.storageValue,
                mimeType = "image/jpeg",
                byteSize = 120_000L,
                durationMs = null,
                width = 1600,
                height = 1200,
                sha256 = "a".repeat(64),
                createdAt = 1_700_000_000_000L,
            ),
        )
        attachmentDao.insert(
            AttachmentEntity(
                uuid = audioUuid,
                entryId = entryId,
                type = AttachmentType.AUDIO.storageValue,
                mimeType = "audio/mp4",
                byteSize = 450_000L,
                durationMs = 42_000L,
                width = null,
                height = null,
                sha256 = "b".repeat(64),
                createdAt = 1_700_000_001_000L,
            ),
        )

        // Updating the entry uses @Update, so child attachments remain intact.
        repository.updateEntry(
            entryId = entryId,
            title = "With media updated",
            body = "Edited text",
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 12, 17),
            tags = emptyList(),
        )
        assertEquals(2, attachmentDao.observeActiveForEntry(entryId).first().size)

        // Deleting the entry marks attachments PENDING_DELETE and sets entryId to null for undo.
        val snapshot = repository.deleteEntry(entryId)!!
        assertEquals(setOf(photoUuid, audioUuid), snapshot.attachmentUuids.toSet())
        assertTrue(attachmentDao.observeActiveForEntry(entryId).first().isEmpty())
        assertEquals(2, attachmentDao.getAllPendingDeletes().size)

        // Restoring the entry reattaches and reactivates both rows.
        val restoredId = repository.restoreEntry(snapshot)
        assertEquals(entryId, restoredId)
        assertEquals(2, attachmentDao.observeActiveForEntry(entryId).first().size)
        assertTrue(attachmentDao.getAllPendingDeletes().isEmpty())

        // Deleting again and purging removes the pending rows completely.
        val secondSnapshot = repository.deleteEntry(entryId)!!
        repository.purgeDeletedEntryAttachments(secondSnapshot)
        assertTrue(attachmentDao.getAllOnce().isEmpty())
    }
}
