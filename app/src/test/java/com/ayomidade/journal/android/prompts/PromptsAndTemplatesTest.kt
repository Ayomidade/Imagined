package com.ayomidade.journal.android.prompts

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.TemplateRepository
import com.ayomidade.journal.android.model.CalendarDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class PromptsAndTemplatesTest {

    private lateinit var database: JournalDatabase
    private lateinit var templateRepository: TemplateRepository
    private var now = 1_750_000_000_000L

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = JournalDatabase.buildInMemory(context)
        templateRepository = TemplateRepository(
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
    fun builtInPrompts_coverAllThemesWithUniqueIdsAndTexts() {
        assertTrue(WritingPrompts.ALL.size >= 40)
        assertEquals(PromptTheme.entries.toSet(), WritingPrompts.ALL.map { it.theme }.toSet())
        assertEquals(WritingPrompts.ALL.size, WritingPrompts.ALL.map { it.id }.toSet().size)
        assertEquals(WritingPrompts.ALL.size, WritingPrompts.ALL.map { it.text }.toSet().size)
        assertTrue(BuiltInTemplates.ALL.size == 5)
    }

    @Test
    fun promptOfTheDay_isDeterministicAndConsecutiveDaysDiffer() {
        val start = CalendarDate(2025, 1, 1)
        var prev = WritingPrompts.promptOfTheDay(start)
        assertEquals(prev, WritingPrompts.promptOfTheDay(start))

        var current = start
        repeat(500) {
            current = current.plusDays(1)
            val next = WritingPrompts.promptOfTheDay(current)
            assertNotEquals("Consecutive days matched on ${current.toIsoString()}", prev.id, next.id)
            assertEquals(next, WritingPrompts.promptOfTheDay(current))
            prev = next
        }
    }

    @Test
    fun randomPrompt_excludesGivenId() {
        val excluded = WritingPrompts.ALL.first().id
        val rng = Random(42)
        repeat(50) {
            assertNotEquals(excluded, WritingPrompts.randomPrompt(excludeId = excluded, random = rng).id)
        }
    }

    @Test
    fun insertPromptAndTemplate_preserveExistingText() {
        assertEquals("Prompt?", WritingPrompts.insertPrompt("", "  Prompt?  ").trimEnd())
        assertEquals(
            "Prompt?\n\nAlready written.",
            WritingPrompts.insertPrompt("Already written.", "Prompt?"),
        )
        assertEquals(
            "Line 1\nLine 2",
            WritingPrompts.insertTemplate("", "Line 1\nLine 2   "),
        )
        assertEquals(
            "Existing note.\n\nSection A:\nSection B:",
            WritingPrompts.insertTemplate("Existing note.  ", "Section A:\nSection B:"),
        )
    }

    @Test
    fun templateRepository_crudAndReorder() = runBlocking {
        assertNull(templateRepository.createTemplate("   ", "body"))

        val idA = templateRepository.createTemplate("Morning", "Intention:\n")!!
        val idB = templateRepository.createTemplate("Evening", "Highlight:\n")!!
        val idC = templateRepository.createTemplate("Weekend", "Plans:\n")!!

        val initial = templateRepository.observeTemplates().first()
        assertEquals(listOf("Morning", "Evening", "Weekend"), initial.map { it.name })
        assertEquals(3, initial.map { it.uuid }.toSet().size)

        assertTrue(templateRepository.updateTemplate(idB, "Night check-in", "Gratitude:\n"))
        assertFalse(templateRepository.updateTemplate(idB, "   ", "Ignored"))
        assertEquals("Night check-in", templateRepository.getTemplatesOnce().first { it.id == idB }.name)

        // Move Weekend from index 2 to index 0.
        assertTrue(templateRepository.moveTemplate(2, 0))
        val reordered = templateRepository.getTemplatesOnce()
        assertEquals(listOf(idC, idA, idB), reordered.map { it.id })
        assertEquals(listOf(0, 1, 2), reordered.map { it.sortOrder })

        // Out-of-bounds move is rejected.
        assertFalse(templateRepository.moveTemplate(0, 10))
        assertFalse(templateRepository.moveTemplate(1, 1))

        templateRepository.deleteTemplate(idA)
        val remaining = templateRepository.observeTemplates().first()
        assertNotNull(remaining.firstOrNull { it.id == idC })
        assertEquals(listOf(idC, idB), remaining.map { it.id })
    }
}
