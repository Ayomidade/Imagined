package com.ayomidade.journal.android.prompts

import com.ayomidade.journal.android.i18n.AppLanguage
import com.ayomidade.journal.android.i18n.TextNormalizer
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.patterns.WeeklyReviewCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.random.Random

class LocalPromptPacksTest {

    private val languages = listOf(
        AppLanguage.EN,
        AppLanguage.PCM,
        AppLanguage.YO,
        AppLanguage.IG,
        AppLanguage.HA,
    )

    private val forbiddenWords = Regex(
        """\b(god|allah|jesus|christ|church|mosque|pastor|imam|bible|quran|pray|prayer|heaven|hell|devil|satan|olodumare|chukwu|election|president|governor|senator|politician|vote|apc|pdp)\b""",
        RegexOption.IGNORE_CASE,
    )

    @Test
    fun eachLanguagePack_hasAtLeast40UniqueNfcNeutralPromptsAndSeparateTexts() {
        val textSets = HashMap<AppLanguage, Set<String>>()
        for (lang in languages) {
            val pack = LocalPromptPacks.promptsFor(lang)
            assertTrue("Expected >= 40 prompts for $lang, got ${pack.size}", pack.size >= 40)
            assertEquals("Duplicate prompt IDs in $lang", pack.size, pack.map { it.id }.toSet().size)
            assertEquals("Duplicate prompt texts in $lang", pack.size, pack.map { it.text }.toSet().size)
            assertTrue("Missing EVERYDAY_LIFE theme in $lang", pack.any { it.theme == PromptTheme.EVERYDAY_LIFE })
            for (prompt in pack) {
                assertTrue("Blank prompt ${prompt.id}", prompt.text.isNotBlank())
                assertTrue("Non-NFC prompt ${prompt.id}", TextNormalizer.isNfc(prompt.text))
                assertFalse("Em dash in ${prompt.id}", prompt.text.contains('\u2014'))
                assertFalse("En dash in ${prompt.id}", prompt.text.contains('\u2013'))
                val folded = TextNormalizer.stripDiacriticsAndFold(prompt.text)
                assertFalse(
                    "Forbidden religious/political word in ${prompt.id}: ${prompt.text}",
                    forbiddenWords.containsMatchIn(folded),
                )
            }
            textSets[lang] = pack.map { it.text }.toSet()
        }

        // Verify packs are distinct (no literal text copies across languages).
        for (i in languages.indices) {
            for (j in i + 1 until languages.size) {
                val overlap = textSets.getValue(languages[i]).intersect(textSets.getValue(languages[j]))
                assertTrue(
                    "Unexpected overlapping prompts between ${languages[i]} and ${languages[j]}: $overlap",
                    overlap.isEmpty(),
                )
            }
        }

        val englishEveryday = WritingPrompts.ALL.filter { it.theme == PromptTheme.EVERYDAY_LIFE }
        assertTrue("Expected >= 5 Everyday life prompts in English", englishEveryday.size >= 5)
    }

    @Test
    fun builtInTemplates_have5LocalizedNfcEntriesPerLanguageWithStableIds() {
        val expectedIds = BuiltInTemplates.ALL.map { it.id }
        assertEquals(5, expectedIds.size)
        for (lang in languages) {
            val templates = LocalPromptPacks.builtInTemplatesFor(lang)
            assertEquals("Template IDs mismatch for $lang", expectedIds, templates.map { it.id })
            for (template in templates) {
                assertTrue("Blank template name for $lang:${template.id}", template.name.isNotBlank())
                assertTrue("Blank template body for $lang:${template.id}", template.body.isNotBlank())
                assertTrue("Non-NFC template name for $lang:${template.id}", TextNormalizer.isNfc(template.name))
                assertTrue("Non-NFC template body for $lang:${template.id}", TextNormalizer.isNfc(template.body))
                assertFalse(
                    "Forbidden word in template $lang:${template.id}",
                    forbiddenWords.containsMatchIn(TextNormalizer.stripDiacriticsAndFold(template.body)),
                )
            }
        }
    }

    @Test
    fun promptOfTheDay_andRandomPrompt_andWeeklyPrompt_respectLanguageAndFallback() {
        val start = CalendarDate(2026, 1, 1)
        for (lang in languages) {
            val poolIds = LocalPromptPacks.promptsFor(lang).map { it.id }.toSet()
            var prev = WritingPrompts.promptOfTheDay(start, lang)
            assertTrue(prev.id in poolIds)
            var current = start
            repeat(500) {
                current = current.plusDays(1)
                val next = WritingPrompts.promptOfTheDay(current, lang)
                assertTrue(next.id in poolIds)
                assertNotEquals("Consecutive duplicate in $lang on ${current.toIsoString()}", prev.id, next.id)
                prev = next
            }
            val rand = WritingPrompts.randomPrompt(excludeId = prev.id, random = Random(7), language = lang)
            assertTrue(rand.id in poolIds)
            assertNotEquals(prev.id, rand.id)

            val weekly = WeeklyReviewCalculator.weeklyPromptFor(start, lang)
            assertTrue("Weekly prompt not in $lang pack", weekly.id in poolIds)
        }

        // SYSTEM resolves current default locale and falls back to English for unsupported locales.
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("yo-NG"))
            assertEquals(LocalPromptPacks.YO_PROMPTS, LocalPromptPacks.promptsFor(AppLanguage.SYSTEM))
            assertTrue(WritingPrompts.promptOfTheDay(start, AppLanguage.SYSTEM).id.startsWith("yo_"))

            Locale.setDefault(Locale.FRANCE)
            assertEquals(WritingPrompts.ALL, LocalPromptPacks.promptsFor(AppLanguage.SYSTEM))
        } finally {
            Locale.setDefault(original)
        }
    }
}
