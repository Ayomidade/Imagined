package com.ayomidade.journal.android.i18n

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.text.font.FontFamily
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.ThemeMode
import com.ayomidade.journal.android.model.WeekStart
import com.ayomidade.journal.android.model.formatMedium
import com.ayomidade.journal.android.model.formatTimeOfDay
import com.ayomidade.journal.android.ui.theme.InterFontFamily
import com.ayomidade.journal.android.ui.theme.LoraFontFamily
import com.ayomidade.journal.android.ui.theme.SpaceGroteskFontFamily
import com.ayomidade.journal.android.ui.theme.veloraTypographyFor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.File
import java.text.Normalizer
import java.time.LocalDate
import java.time.format.FormatStyle
import java.util.Locale
import java.util.UUID
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class LanguageAndTranslationTest {

    private val translationDirs = listOf(
        "pcm" to "app/src/main/res/values-b+pcm/strings.xml",
        "yo" to "app/src/main/res/values-yo/strings.xml",
        "ig" to "app/src/main/res/values-ig/strings.xml",
        "ha" to "app/src/main/res/values-ha/strings.xml",
    )

    private val placeholderRegex = Regex("%(?:\\d+\\$)?[-#+ 0,(]*\\d*(?:\\.\\d+)?[a-zA-Z%]")

    @Test
    fun appLanguage_storageRoundtripAndBetaFlags() {
        for (lang in AppLanguage.entries) {
            assertEquals(lang, AppLanguage.fromStorage(lang.storageValue))
        }
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStorage(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStorage("unknown"))

        assertFalse(AppLanguage.SYSTEM.isBeta)
        assertFalse(AppLanguage.EN.isBeta)
        assertTrue(AppLanguage.PCM.isBeta)
        assertTrue(AppLanguage.YO.isBeta)
        assertTrue(AppLanguage.IG.isBeta)
        assertTrue(AppLanguage.HA.isBeta)

        assertTrue(AppLanguage.YO.usesSystemDiacriticFonts)
        assertTrue(AppLanguage.IG.usesSystemDiacriticFonts)
        assertTrue(AppLanguage.HA.usesSystemDiacriticFonts)
        assertFalse(AppLanguage.EN.usesSystemDiacriticFonts)
        assertFalse(AppLanguage.PCM.usesSystemDiacriticFonts)

        assertEquals(AppLanguage.PCM, AppLanguage.fromLanguageTag("pcm-NG"))
        assertEquals(AppLanguage.YO, AppLanguage.fromLanguageTag("yo_NG"))
        assertEquals(AppLanguage.IG, AppLanguage.fromLanguageTag("ig"))
        assertEquals(AppLanguage.HA, AppLanguage.fromLanguageTag("ha-NG"))
        assertEquals(AppLanguage.EN, AppLanguage.fromLanguageTag("fr-FR"))
    }

    @Test
    fun settingsRepository_switchingLanguagePreservesOtherState() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "lang_prefs_${UUID.randomUUID()}.preferences_pb")
        try {
            val store = PreferenceDataStoreFactory.create(produceFile = { file })
            val repo = SettingsRepository(store)

            repo.setThemeMode(ThemeMode.DARK)
            repo.setWeekStart(WeekStart.SUNDAY)
            repo.setAppLanguage(AppLanguage.YO)
            repo.setLiteModeOverride(true)

            val afterYo = repo.settings.first()
            assertEquals(AppLanguage.YO, afterYo.appLanguage)
            assertEquals(ThemeMode.DARK, afterYo.themeMode)
            assertEquals(WeekStart.SUNDAY, afterYo.weekStart)
            assertEquals(true, afterYo.liteModeOverride)

            repo.setAppLanguage(AppLanguage.PCM)
            val afterPcm = repo.settings.first()
            assertEquals(AppLanguage.PCM, afterPcm.appLanguage)
            assertEquals(ThemeMode.DARK, afterPcm.themeMode)
            assertEquals(WeekStart.SUNDAY, afterPcm.weekStart)
            assertEquals(true, afterPcm.liteModeOverride)
        } finally {
            file.delete()
        }
    }

    @Test
    fun typography_switchesToSystemFontsForDiacriticLanguages() {
        val bundled = veloraTypographyFor(useSystemFonts = false)
        assertEquals(SpaceGroteskFontFamily, bundled.titleLarge.fontFamily)
        assertEquals(InterFontFamily, bundled.bodyMedium.fontFamily)
        assertEquals(LoraFontFamily, bundled.bodyLarge.fontFamily)

        val system = veloraTypographyFor(useSystemFonts = true)
        assertEquals(FontFamily.SansSerif, system.titleLarge.fontFamily)
        assertEquals(FontFamily.SansSerif, system.bodyMedium.fontFamily)
        assertEquals(FontFamily.Serif, system.bodyLarge.fontFamily)
    }

    @Test
    fun formatting_handlesAllLanguagesIncludingPidginFallback() {
        val pcmLocale = LanguageManager.resolveFormattingLocale(AppLanguage.PCM)
        assertEquals("en", pcmLocale.language)

        val date = LocalDate.of(2026, 12, 18)
        val calDate = CalendarDate(2026, 12, 18)
        for (lang in AppLanguage.entries) {
            val formattedNum = LanguageManager.formatNumber(12345, lang)
            assertTrue("Empty number for $lang", formattedNum.isNotBlank())
            val formattedDate = LanguageManager.formatDate(date, FormatStyle.MEDIUM, lang)
            assertTrue("Empty date for $lang", formattedDate.isNotBlank())
        }

        val rawPcm = Locale.forLanguageTag("pcm-NG")
        assertTrue(calDate.formatMedium(rawPcm).isNotBlank())
        assertTrue(calDate.formatFull(rawPcm).isNotBlank())
        assertTrue(formatTimeOfDay(1_766_000_000_000L, rawPcm).isNotBlank())
    }

    @Test
    fun resources_translatedStringsResolveAndMissingKeysFallBackToEnglish() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val enConfig = Configuration(base.resources.configuration).apply { setLocale(Locale.ENGLISH) }
        val enCtx = base.createConfigurationContext(enConfig)

        val yoConfig = Configuration(base.resources.configuration).apply { setLocale(Locale.forLanguageTag("yo")) }
        val yoCtx = base.createConfigurationContext(yoConfig)
        assertEquals("Èdè", yoCtx.getString(R.string.settings_language_title))
        assertNotEquals(enCtx.getString(R.string.settings_language_title), yoCtx.getString(R.string.settings_language_title))

        // App name is unchanged across locales / falls back cleanly.
        assertEquals(enCtx.getString(R.string.app_name), yoCtx.getString(R.string.app_name))

        val pcmConfig = Configuration(base.resources.configuration).apply { setLocale(Locale.forLanguageTag("pcm")) }
        val pcmCtx = base.createConfigurationContext(pcmConfig)
        assertTrue(pcmCtx.getString(R.string.settings_language_title).isNotBlank())
        assertTrue(pcmCtx.getString(R.string.app_name).isNotBlank())
    }

    @Test
    fun translationXml_keysPlaceholdersPluralsAndNfcAreValid() {
        assertFalse(TextNormalizer.isNfc("e\u0323\u0301"))
        assertTrue(TextNormalizer.isNfc(Normalizer.normalize("e\u0323\u0301", Normalizer.Form.NFC)))

        val root = findRepoRoot()
        val baseFile = File(root, "app/src/main/res/values/strings.xml")
        val baseParsed = parseStringsXml(baseFile)
        assertTrue("Expected base strings", baseParsed.strings.size > 500)
        assertTrue("Expected base plurals", baseParsed.plurals.isNotEmpty())

        assertFileIsNfcAndNoEmDash(baseFile)

        for ((code, relPath) in translationDirs) {
            val file = File(root, relPath)
            assertTrue("Missing translation file: $relPath", file.isFile)
            assertFileIsNfcAndNoEmDash(file)

            val parsed = parseStringsXml(file)
            for ((key, value) in parsed.strings) {
                val baseVal = baseParsed.strings[key]
                assertTrue("[$code] Unknown string key '$key'", baseVal != null)
                assertTrue("[$code] Blank translation for '$key'", value.isNotBlank())
                assertEquals(
                    "[$code] Placeholder mismatch on '$key'",
                    extractPlaceholders(baseVal!!),
                    extractPlaceholders(value),
                )
            }
            for ((key, items) in parsed.plurals) {
                val baseItems = baseParsed.plurals[key]
                assertTrue("[$code] Unknown plurals key '$key'", baseItems != null)
                assertTrue("[$code] Plural '$key' missing 'other'", items.containsKey("other"))
                val expectedPlaceholders = extractPlaceholders(baseItems!!["other"] ?: "")
                for ((quantity, text) in items) {
                    assertTrue("[$code] Blank plural '$key[$quantity]'", text.isNotBlank())
                    assertEquals(
                        "[$code] Placeholder mismatch on plural '$key[$quantity]'",
                        expectedPlaceholders,
                        extractPlaceholders(text),
                    )
                }
            }
        }
    }

    @Test
    fun localesConfig_andReviewDocsAreCompleteWithNoEmDashes() {
        val root = findRepoRoot()
        val localesConfig = File(root, "app/src/main/res/xml/locales_config.xml").readText()
        for (tag in listOf("en", "pcm", "yo", "ig", "ha")) {
            assertTrue("Missing locale '$tag' in locales_config.xml", localesConfig.contains("android:name=\"$tag\""))
        }

        val baseParsed = parseStringsXml(File(root, "app/src/main/res/values/strings.xml"))
        val allBaseKeys = baseParsed.strings.keys + baseParsed.plurals.keys.map { "plurals:$it" }

        for ((code, _) in translationDirs) {
            val reviewFile = File(root, "TRANSLATION_REVIEW_$code.md")
            assertTrue("Missing TRANSLATION_REVIEW_$code.md", reviewFile.isFile)
            val content = reviewFile.readText()
            assertFalse("Em dash in ${reviewFile.name}", content.contains('\u2014'))
            assertFalse("En dash in ${reviewFile.name}", content.contains('\u2013'))
            val missing = allBaseKeys.filterNot { content.contains("`$it`") }
            assertTrue(
                "TRANSLATION_REVIEW_$code.md missing ${missing.size} keys (first: ${missing.take(5)})",
                missing.isEmpty(),
            )
        }

        for (doc in listOf("README.md", "RELEASE_CHECKLIST.md")) {
            val text = File(root, doc).readText()
            assertFalse("Em dash found in $doc", text.contains('\u2014'))
            assertFalse("En dash found in $doc", text.contains('\u2013'))
        }
    }

    @Test
    fun kotlinSources_haveNoHardcodedTextOrContentDescriptionLiterals() {
        val root = findRepoRoot()
        val srcDir = File(root, "app/src/main/java")
        val hardcodedRegex = Regex("""\b(?:Text\s*\(\s*(?:text\s*=\s*)?"([^"$]*[A-Za-z][^"$]*)"|contentDescription\s*=\s*"([^"$]*[A-Za-z][^"$]*)")""")
        val hits = mutableListOf<String>()
        srcDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                    val match = hardcodedRegex.find(line)
                    if (match != null) {
                        val literal = match.groupValues[1].ifEmpty { match.groupValues[2] }
                        hits.add("${file.relativeTo(root)}:${idx + 1}: \"$literal\"")
                    }
                }
            }
        assertTrue("Found hardcoded UI text literals:\n${hits.joinToString("\n")}", hits.isEmpty())
    }

    private fun assertFileIsNfcAndNoEmDash(file: File) {
        val text = file.readText()
        assertFalse("Em dash found in ${file.path}", text.contains('\u2014'))
        assertFalse("En dash found in ${file.path}", text.contains('\u2013'))
        assertTrue("Non-NFC Unicode text found in ${file.path}", TextNormalizer.isNfc(text))
    }

    private fun extractPlaceholders(value: String): List<String> =
        placeholderRegex.findAll(value)
            .map { it.value }
            .filter { it != "%%" }
            .sorted()
            .toList()

    private data class ParsedResources(
        val strings: Map<String, String>,
        val plurals: Map<String, Map<String, String>>,
    )

    private fun parseStringsXml(file: File): ParsedResources {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val strings = LinkedHashMap<String, String>()
        val stringNodes = doc.getElementsByTagName("string")
        for (i in 0 until stringNodes.length) {
            val el = stringNodes.item(i) as Element
            strings[el.getAttribute("name")] = el.textContent
        }
        val plurals = LinkedHashMap<String, Map<String, String>>()
        val pluralNodes = doc.getElementsByTagName("plurals")
        for (i in 0 until pluralNodes.length) {
            val el = pluralNodes.item(i) as Element
            val items = LinkedHashMap<String, String>()
            val itemNodes = el.getElementsByTagName("item")
            for (j in 0 until itemNodes.length) {
                val itemEl = itemNodes.item(j) as Element
                items[itemEl.getAttribute("quantity")] = itemEl.textContent
            }
            plurals[el.getAttribute("name")] = items
        }
        return ParsedResources(strings, plurals)
    }

    private fun findRepoRoot(): File {
        var dir: File? = File(".").canonicalFile
        while (dir != null) {
            if (File(dir, "gradle/libs.versions.toml").isFile && File(dir, "app/build.gradle.kts").isFile) {
                return dir
            }
            dir = dir.parentFile
        }
        error("Could not locate repository root")
    }
}
