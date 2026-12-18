package com.ayomidade.journal.android.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.PinToggleResult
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class PinnedEntriesTest {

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
    fun pinLimitFive_enforcedAndOrderedNewestPinFirst() = runBlocking {
        val ids = (1..6).map { i ->
            repository.createEntry(
                title = "Entry $i",
                body = "Body $i",
                mood = Mood.STEADY,
                entryDate = CalendarDate(2026, 12, i),
                tags = emptyList(),
            )
        }

        for (i in 0 until JournalRepository.MAX_PINNED_ENTRIES) {
            assertEquals(PinToggleResult.Pinned, repository.togglePin(ids[i]))
        }
        assertEquals(PinToggleResult.LimitReached, repository.togglePin(ids[5]))

        val pinned = repository.observePinnedEntries().first()
        assertEquals(listOf(ids[4], ids[3], ids[2], ids[1], ids[0]), pinned.map { it.id })

        // Unpinning frees a slot and returns previous timestamp for undo.
        val unpinResult = repository.togglePin(ids[2])
        assertTrue(unpinResult is PinToggleResult.Unpinned)
        assertFalse(repository.getEntry(ids[2])!!.isPinned)
        assertEquals(PinToggleResult.Pinned, repository.togglePin(ids[5]))
        assertEquals(5, repository.observePinnedEntries().first().size)
    }

    @Test
    fun togglePin_bumpsUpdatedAt_andEditAndDeleteUndoPreservePinnedAt() = runBlocking {
        val id = repository.createEntry(
            title = "Keep me",
            body = "Initial body",
            mood = Mood.GOOD,
            entryDate = CalendarDate(2026, 12, 10),
            tags = listOf("Focus"),
        )
        val created = repository.getEntry(id)!!
        assertNull(created.pinnedAt)

        assertEquals(PinToggleResult.Pinned, repository.togglePin(id))
        val afterPin = repository.getEntry(id)!!
        val originalPinnedAt = afterPin.pinnedAt
        assertNotNull(originalPinnedAt)
        assertTrue(afterPin.updatedAt > created.updatedAt)

        // Editing preserves pinnedAt.
        repository.updateEntry(
            entryId = id,
            title = "Keep me updated",
            body = "Updated body",
            mood = Mood.BRIGHT,
            entryDate = CalendarDate(2026, 12, 10),
            tags = listOf("Focus"),
        )
        assertEquals(originalPinnedAt, repository.getEntry(id)!!.pinnedAt)

        // Deleting and restoring preserves pinnedAt.
        val snapshot = repository.deleteEntry(id)!!
        assertEquals(originalPinnedAt, snapshot.pinnedAt)
        val restoredId = repository.restoreEntry(snapshot)
        assertEquals(originalPinnedAt, repository.getEntry(restoredId)!!.pinnedAt)

        // Unpin bumps updatedAt and setPinnedAt restores the exact previous timestamp.
        val beforeUnpin = repository.getEntry(restoredId)!!.updatedAt
        val unpin = repository.togglePin(restoredId) as PinToggleResult.Unpinned
        val afterUnpin = repository.getEntry(restoredId)!!
        assertNull(afterUnpin.pinnedAt)
        assertTrue(afterUnpin.updatedAt > beforeUnpin)

        assertTrue(repository.setPinnedAt(restoredId, unpin.previousPinnedAt))
        assertEquals(unpin.previousPinnedAt, repository.getEntry(restoredId)!!.pinnedAt)
    }

    @Test
    fun togglePin_missingEntry_returnsNotFound() = runBlocking {
        assertEquals(PinToggleResult.NotFound, repository.togglePin(99_999L))
    }
}
