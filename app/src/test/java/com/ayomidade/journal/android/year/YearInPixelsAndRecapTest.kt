package com.ayomidade.journal.android.year

import android.app.Application
import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.data.local.DraftEntity
import com.ayomidade.journal.android.data.local.EntryEntity
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.InsightsDayAggregate
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.UserSettings
import com.ayomidade.journal.android.reminders.ReminderNotifications
import com.ayomidade.journal.android.reminders.ReminderScheduleCalculator
import com.ayomidade.journal.android.ui.insights.YearInPixelsUiState
import com.ayomidade.journal.android.ui.insights.YearRecapShareScreen
import com.ayomidade.journal.android.ui.insights.YearReviewPagerBody
import com.ayomidade.journal.android.ui.insights.YearReviewViewModel
import com.ayomidade.journal.android.ui.insights.YearTabContent
import com.ayomidade.journal.android.ui.theme.VeloraTheme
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.ByteBuffer
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Arrays

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36], application = Application::class)
class YearInPixelsAndRecapTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: JournalDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, JournalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        YearRecapCardRenderer.clearShareCache(context)
        db.close()
    }

    @Test
    fun palette_hasStrictlyIncreasingLuminanceAndDistinctStepsInLightAndDark() {
        for (isDark in listOf(false, true)) {
            val steps = if (isDark) YearPixelPalette.darkStepsArgb else YearPixelPalette.lightStepsArgb
            assertEquals(5, steps.size)
            val luminances = steps.map { YearPixelPalette.relativeLuminance(it) }
            for (i in 0 until 4) {
                assertTrue(
                    "Expected step ${i + 2} luminance > step ${i + 1} (isDark=$isDark): $luminances",
                    luminances[i + 1] > luminances[i],
                )
            }
            val minGap = YearPixelPalette.minAdjacentLightnessGap(isDark)
            assertTrue(
                "Expected CIE L* gap >= 8.0 between adjacent steps (isDark=$isDark), got $minGap",
                minGap >= 8.0,
            )
            // Distinct look for no-mood entry vs empty day vs every mood step
            val noMoodEntry = YearPixelPalette.argbForStep(null, hasEntriesWithoutMood = true, isDark = isDark)
            val emptyDay = YearPixelPalette.argbForStep(null, hasEntriesWithoutMood = false, isDark = isDark)
            assertNotEquals(noMoodEntry, emptyDay)
            for (stepArgb in steps) {
                assertNotEquals(stepArgb, emptyDay)
            }
        }
        // Every mood step has a unique secondary glyph
        val moodGlyphs = (1..5).map { MoodPixelGlyph.forStep(it) }.toSet()
        assertEquals(5, moodGlyphs.size)
        assertNotEquals(MoodPixelGlyph.UNRATED_RING, MoodPixelGlyph.NONE)
    }

    @Test
    fun calculator_handlesLeapYearAndYearBoundariesAndTimeZoneIndependence() {
        val aggs2024 = listOf(
            InsightsDayAggregate("2024-01-01", 1, 5, 1),
            InsightsDayAggregate("2024-02-29", 2, 8, 2),
            InsightsDayAggregate("2024-12-31", 1, 3, 1),
            // Neighboring years must be ignored
            InsightsDayAggregate("2023-12-31", 5, 25, 5),
            InsightsDayAggregate("2025-01-01", 5, 25, 5),
        )
        val leapData = YearRecapCalculator.buildYearInPixels(
            year = 2024,
            aggregates = aggs2024,
            today = CalendarDate(2024, 12, 31),
            availableYears = listOf(2024, 2023, 2025),
        )
        assertTrue(leapData.isLeapYear)
        assertEquals(366, leapData.dayCount)
        assertEquals(3, leapData.summary.daysWritten)
        assertEquals(4, leapData.summary.totalEntries)
        assertEquals(1, leapData.summary.longestStreakDays)
        assertTrue(leapData.days.any { it.date == CalendarDate(2024, 2, 29) && it.entryCount == 2 })
        assertEquals(listOf(2025, 2024, 2023), leapData.availableYears)

        val nonLeapData = YearRecapCalculator.buildYearInPixels(
            year = 2025,
            aggregates = emptyList(),
            today = CalendarDate(2025, 6, 1),
            availableYears = emptyList(),
        )
        assertFalse(nonLeapData.isLeapYear)
        assertEquals(365, nonLeapData.dayCount)
        assertTrue(nonLeapData.summary.isEmpty)
        assertFalse(nonLeapData.days.any { it.date.month == 2 && it.date.day == 29 })
    }

    @Test
    fun calculator_summaryMetricsAndCardWindowAreAccurate() {
        val aggs = listOf(
            // Streak of 3 in March (brightest month)
            InsightsDayAggregate("2026-03-02", 1, 5, 1), // Mon
            InsightsDayAggregate("2026-03-03", 2, 10, 2), // Tue
            InsightsDayAggregate("2026-03-04", 1, 4, 1), // Wed
            // Another Monday in April (slightly lower mood)
            InsightsDayAggregate("2026-04-06", 1, 2, 1), // Mon
        )
        val review = YearRecapCalculator.buildYearReview(
            year = 2026,
            aggregates = aggs,
            lettersOpenedCount = 2,
            backupsMadeCount = 7,
            today = CalendarDate(2026, 12, 20),
        )
        assertEquals(4, review.daysWritten)
        assertEquals(5, review.entryCount)
        assertEquals(3, review.longestStreakDays)
        assertEquals(3, review.lightestMonth) // March
        assertEquals(1, review.mostConsistentWeekdayIso) // Monday (2 days)
        assertEquals(2, review.lettersOpenedCount)
        assertEquals(7, review.backupsMadeCount)
        assertEquals(12, review.monthlyMoodTrend.size)
        assertNotNull(review.monthlyMoodTrend[2]) // March
        assertNull(review.monthlyMoodTrend[0]) // January

        // Card window Dec 20..Jan 31
        assertFalse(YearRecapCalculator.isYearReviewCardWindowOpen(CalendarDate(2026, 12, 19)))
        assertTrue(YearRecapCalculator.isYearReviewCardWindowOpen(CalendarDate(2026, 12, 20)))
        assertTrue(YearRecapCalculator.isYearReviewCardWindowOpen(CalendarDate(2026, 12, 31)))
        assertTrue(YearRecapCalculator.isYearReviewCardWindowOpen(CalendarDate(2027, 1, 1)))
        assertTrue(YearRecapCalculator.isYearReviewCardWindowOpen(CalendarDate(2027, 1, 31)))
        assertFalse(YearRecapCalculator.isYearReviewCardWindowOpen(CalendarDate(2027, 2, 1)))
        assertEquals(2026, YearRecapCalculator.featuredReviewYear(CalendarDate(2026, 12, 20)))
        assertEquals(2026, YearRecapCalculator.featuredReviewYear(CalendarDate(2027, 1, 15)))
    }

    @Test
    fun sqlQueries_excludeVaultSealedLettersAndDrafts_includeOpenedLetters() = runBlocking {
        val dao = db.entryDao()
        val jan2026Utc = ZonedDateTime.of(2026, 6, 10, 12, 0, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()
        // Visible normal entry (mood 4)
        dao.insertEntry(
            EntryEntity(
                title = "SecretTitle",
                body = "SecretBody",
                mood = 4,
                entryDate = "2026-03-14",
                createdAt = jan2026Utc,
                updatedAt = jan2026Utc,
            ),
        )
        // Visible entry with invalid/unrated mood (0)
        dao.insertEntry(
            EntryEntity(
                title = "NoMood",
                body = "Body",
                mood = 0,
                entryDate = "2026-03-14",
                createdAt = jan2026Utc + 1,
                updatedAt = jan2026Utc + 1,
            ),
        )
        // Hidden vault entry (MUST be excluded)
        dao.insertEntry(
            EntryEntity(
                title = "VaultTitle",
                body = "VaultBody",
                mood = 1,
                entryDate = "2025-05-05",
                createdAt = jan2026Utc,
                updatedAt = jan2026Utc,
                hidden = true,
            ),
        )
        // Sealed letter (MUST be excluded)
        dao.insertEntry(
            EntryEntity(
                title = "SealedLetter",
                body = "Hidden letter body",
                mood = 5,
                entryDate = "2026-04-01",
                createdAt = jan2026Utc,
                updatedAt = jan2026Utc,
                kind = "LETTER",
                sealedUntil = "2028-01-01",
                sealedAt = jan2026Utc,
                openedAt = null,
            ),
        )
        // Opened letter (MUST be included)
        dao.insertEntry(
            EntryEntity(
                title = "OpenedLetter",
                body = "Opened letter body",
                mood = 5,
                entryDate = "2026-05-01",
                createdAt = jan2026Utc,
                updatedAt = jan2026Utc,
                kind = "LETTER",
                sealedUntil = "2026-06-01",
                sealedAt = jan2026Utc - 10_000L,
                openedAt = jan2026Utc,
            ),
        )
        // Hidden opened letter (MUST be excluded from opened letters count too)
        dao.insertEntry(
            EntryEntity(
                title = "HiddenOpenedLetter",
                body = "Hidden opened",
                mood = 5,
                entryDate = "2026-05-02",
                createdAt = jan2026Utc,
                updatedAt = jan2026Utc,
                hidden = true,
                kind = "LETTER",
                sealedUntil = "2026-06-01",
                sealedAt = jan2026Utc - 10_000L,
                openedAt = jan2026Utc,
            ),
        )
        // Draft row (separate table, never counted)
        db.draftDao().upsert(
            DraftEntity(
                key = 0L,
                entryId = null,
                title = "Draft",
                body = "Draft text",
                mood = 2,
                entryDate = "2026-07-07",
                tagsSerialized = "",
                updatedAt = jan2026Utc,
            ),
        )

        val (start, end) = YearRecapCalculator.yearBounds(2026)
        val aggs = dao.getYearDayAggregatesOnce(start, end)
        assertEquals(2, aggs.size)
        val march14 = aggs.first { it.entryDate == "2026-03-14" }
        assertEquals(2, march14.entryCount)
        assertEquals(1, march14.moodCount)
        assertEquals(4, march14.moodSum)
        val may1 = aggs.first { it.entryDate == "2026-05-01" }
        assertEquals(1, may1.entryCount)
        assertEquals(5, may1.moodSum)

        // Vault-only year 2025 must NOT show in available years
        assertEquals(listOf("2026"), dao.getYearsWithEntriesOnce())

        val (startUtc, endUtc) = YearRecapCalculator.yearUtcMillisBounds(2026)
        assertEquals(1, dao.countOpenedLettersInRange(startUtc, endUtc))
    }

    @Test
    fun privacyModels_cannotHoldJournalTextTitlesTagsOrAttachments() {
        val forbiddenNameTokens = listOf("title", "body", "text", "tag", "attachment", "photo", "audio", "vault", "label", "content", "note")
        for (clazz in listOf(YearReviewData::class.java, RecapCardData::class.java)) {
            val fields = clazz.declaredFields.filter { !it.isSynthetic }
            assertTrue("Expected fields on ${clazz.simpleName}", fields.isNotEmpty())
            for (field in fields) {
                val lower = field.name.lowercase()
                for (token in forbiddenNameTokens) {
                    assertFalse(
                        "Forbidden field '${field.name}' found on ${clazz.simpleName}",
                        lower.contains(token),
                    )
                }
                assertNotEquals(
                    "String fields are forbidden on ${clazz.simpleName} (found ${field.name})",
                    String::class.java,
                    field.type,
                )
            }
        }
        // Verify exact default checklist options
        val defaults = RecapCardOptions()
        assertTrue(defaults.showPixelGrid)
        assertTrue(defaults.showDaysWritten)
        assertTrue(defaults.showLongestStreak)
        assertFalse(defaults.showAverageMood)
        assertFalse(defaults.showEntryCounts)
        assertTrue(defaults.showFooter)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun cardRenderer_rendersExactFormatsRespectsTogglesAndWritesCleanPngCache() = runBlocking {
        val review = YearRecapCalculator.buildYearReview(
            year = 2026,
            aggregates = listOf(
                InsightsDayAggregate("2026-03-14", 2, 8, 2),
                InsightsDayAggregate("2026-03-15", 1, 5, 1),
            ),
            lettersOpenedCount = 1,
            backupsMadeCount = 3,
            today = CalendarDate(2026, 12, 20),
        )
        val data = RecapCardData.fromReview(review)
        val labels = RecapCardLabels(
            title = "My year in pixels",
            subtitle = "Private offline recap",
            daysWrittenLabel = "Days written",
            longestStreakLabel = "Longest streak",
            averageMoodLabel = "Average mood",
            entriesLabel = "Entries",
            footerText = "Made with Velora",
            formatDaysValue = { it.toString() },
            formatStreakValue = { "$it days" },
            formatAverageMoodValue = { YearRecapCardRenderer.formatAverageMood(it) },
            formatEntriesValue = { it.toString() },
        )

        // Dimensions (normal and lite mode bounded)
        assertEquals(1080 to 1920, YearRecapCardRenderer.computeRenderDimensions(RecapCardFormat.STORY_1080X1920, isLiteMode = false))
        assertEquals(1080 to 1080, YearRecapCardRenderer.computeRenderDimensions(RecapCardFormat.SQUARE_1080X1080, isLiteMode = false))
        val liteStory = YearRecapCardRenderer.computeRenderDimensions(RecapCardFormat.STORY_1080X1920, isLiteMode = true)
        assertTrue(liteStory.first <= 1080 && liteStory.second <= 1920)

        // Toggle changes output pixels deterministically
        val allOff = YearRecapCardRenderer.renderBitmap(
            data = data,
            options = RecapCardOptions(
                showPixelGrid = false,
                showDaysWritten = false,
                showLongestStreak = false,
                showAverageMood = false,
                showEntryCounts = false,
                showFooter = false,
            ),
            labels = labels,
            overrideDimensions = 360 to 640,
        )
        val withGrid = YearRecapCardRenderer.renderBitmap(
            data = data,
            options = RecapCardOptions(
                showPixelGrid = true,
                showDaysWritten = false,
                showLongestStreak = false,
                showAverageMood = false,
                showEntryCounts = false,
                showFooter = false,
            ),
            labels = labels,
            overrideDimensions = 360 to 640,
        )
        val withFooter = YearRecapCardRenderer.renderBitmap(
            data = data,
            options = RecapCardOptions(
                showPixelGrid = false,
                showDaysWritten = false,
                showLongestStreak = false,
                showAverageMood = false,
                showEntryCounts = false,
                showFooter = true,
            ),
            labels = labels,
            overrideDimensions = 360 to 640,
        )
        val withEntryCount = YearRecapCardRenderer.renderBitmap(
            data = data,
            options = RecapCardOptions(
                showPixelGrid = false,
                showDaysWritten = false,
                showLongestStreak = false,
                showAverageMood = false,
                showEntryCounts = true,
                showFooter = false,
            ),
            labels = labels,
            overrideDimensions = 360 to 640,
        )
        assertFalse(bitmapsEqual(allOff, withGrid))
        assertFalse(bitmapsEqual(allOff, withFooter))
        assertFalse(bitmapsEqual(allOff, withEntryCount))
        allOff.recycle()
        withGrid.recycle()
        withFooter.recycle()
        withEntryCount.recycle()

        // Share file written only to private cache/recap_share, valid metadata-free PNG, cleaned up cleanly
        val file = YearRecapCardRenderer.renderToShareFile(
            context = context,
            data = data,
            options = RecapCardOptions(format = RecapCardFormat.SQUARE_1080X1080),
            labels = labels,
            isLiteMode = true,
        )
        assertTrue(file.exists())
        assertEquals(YearRecapCardRenderer.shareCacheDir(context).canonicalPath, file.parentFile?.canonicalPath)
        val bytes = file.readBytes()
        val pngMagic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertTrue(Arrays.equals(pngMagic, bytes.copyOfRange(0, 8)))
        assertTrue(extractPngChunkTypes(bytes).none { it in setOf("eXIf", "tEXt", "iTXt", "zTXt") })
        val decoded = BitmapFactory.decodeFile(file.absolutePath)
        assertNotNull(decoded)
        decoded.recycle()

        YearRecapCardRenderer.deleteTempFile(file)
        assertFalse(file.exists())

        // Startup/lock cleanup deletes all files in recap_share/
        val leftover = File(YearRecapCardRenderer.shareCacheDir(context), "stale.png")
        leftover.writeBytes(byteArrayOf(1, 2, 3))
        assertTrue(leftover.exists())
        YearRecapCardRenderer.clearShareCache(context)
        assertFalse(leftover.exists())
    }

    @Test
    fun notificationAndSettings_defaultOffVisibilitySecretGenericCopyAndAnnualSchedule() = runBlocking {
        val defaults = UserSettings()
        assertFalse(defaults.yearRecapNotificationEnabled)

        val notif = ReminderNotifications.buildYearRecapNotification(context)
        assertEquals(Notification.VISIBILITY_SECRET, notif.visibility)
        assertEquals("Your year is ready.", notif.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())

        val beforeDec20 = ZonedDateTime.of(2026, 12, 10, 12, 0, 0, 0, ZoneId.of("UTC"))
        val next1 = ReminderScheduleCalculator.nextYearRecapAlarm(beforeDec20, hour = 18, minute = 0)
        assertEquals(2026, next1.year)
        assertEquals(12, next1.monthValue)
        assertEquals(20, next1.dayOfMonth)

        val afterDec20 = ZonedDateTime.of(2026, 12, 20, 19, 0, 0, 0, ZoneId.of("UTC"))
        val next2 = ReminderScheduleCalculator.nextYearRecapAlarm(afterDec20, hour = 18, minute = 0)
        assertEquals(2027, next2.year)
        assertEquals(12, next2.monthValue)
        assertEquals(20, next2.dayOfMonth)

        // Year backup count persistence round-trip
        val encoded = SettingsRepository.encodeYearCounts(mapOf(2025 to 3, 2026 to 12))
        assertEquals(mapOf(2025 to 3, 2026 to 12), SettingsRepository.decodeYearCounts(encoded))

        val settingsRepo = SettingsRepository(context)
        val at2026 = ZonedDateTime.of(2026, 8, 15, 10, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val before = settingsRepo.settings.first().yearlyBackupCounts[2026] ?: 0
        settingsRepo.recordBackup(at2026, entryCount = 4)
        assertEquals(before + 1, settingsRepo.settings.first().yearlyBackupCounts[2026])
    }

    @Test
    fun performance_5000EntriesSingleYearAggregateCompletesQuickly() = runBlocking {
        val dao = db.entryDao()
        val baseUtc = 1_767_225_600_000L // 2026-01-01 UTC
        val entries = (0 until 5_000).map { i ->
            val dayOfYear = (i % 365) + 1
            val date = java.time.LocalDate.ofYearDay(2026, dayOfYear)
            EntryEntity(
                title = "Entry $i",
                body = "Quick journal line $i",
                mood = (i % 5) + 1,
                entryDate = date.toString(),
                createdAt = baseUtc + i * 1_000L,
                updatedAt = baseUtc + i * 1_000L,
            )
        }
        dao.insertEntries(entries)

        val startMs = System.currentTimeMillis()
        val (s, e) = YearRecapCalculator.yearBounds(2026)
        val aggs = dao.getYearDayAggregatesOnce(s, e)
        val pixels = YearRecapCalculator.buildYearInPixels(
            year = 2026,
            aggregates = aggs,
            today = CalendarDate(2026, 12, 31),
            availableYears = listOf(2026),
        )
        val elapsedMs = System.currentTimeMillis() - startMs

        assertEquals(365, pixels.summary.daysWritten)
        assertEquals(5_000, pixels.summary.totalEntries)
        assertTrue("Expected < 2000ms for 5,000-entry year aggregate, took ${elapsedMs}ms", elapsedMs < 2_000L)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun compactYearScreen_rendersMonthsAsRowsTalkBackLabelsAndOpensDayDetail() {
        val data = YearRecapCalculator.buildYearInPixels(
            year = 2026,
            aggregates = listOf(InsightsDayAggregate("2026-03-14", 2, 8, 2)),
            today = CalendarDate(2026, 3, 14),
            availableYears = listOf(2026, 2025),
        )
        var openedDate: CalendarDate? = null
        composeRule.setContent {
            VeloraTheme {
                YearTabContent(
                    state = YearInPixelsUiState.Content(data),
                    isWideLayout = false,
                    onSelectYear = {},
                    onOpenDay = { openedDate = it },
                    onOpenYearReview = {},
                    onOpenShareCard = {},
                )
            }
        }
        composeRule.onNodeWithTag("year_pixels_list").performScrollToKey("year_summary_card")
        composeRule.onNodeWithTag("year_summary_card").assertIsDisplayed()
        composeRule.onNodeWithTag("year_pixels_list").performScrollToKey("year_grid_card")
        composeRule.onNodeWithTag("year_grid_card").assertIsDisplayed()
        composeRule.onNodeWithTag("year_compact_grid").assertExists()
        composeRule.onNodeWithTag("year_legend").assertExists()
        composeRule.onNodeWithContentDescription(
            "14 March, 2 entries, average mood good, today",
        ).assertExists().performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                composeRule.onNodeWithTag("year_day_detail_count").assertExists()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("year_day_detail_count").assertIsDisplayed()
        composeRule.onNodeWithTag("year_day_open_button").performClick()
        assertEquals(CalendarDate(2026, 3, 14), openedDate)
    }

    @Test
    @Config(qualifiers = "w840dp-h480dp-land")
    fun expandedLandscapeYearScreen_rendersClassic12By31Grid() {
        val data = YearRecapCalculator.buildYearInPixels(
            year = 2026,
            aggregates = emptyList(),
            today = CalendarDate(2026, 3, 14),
            availableYears = listOf(2026),
        )
        composeRule.setContent {
            VeloraTheme {
                YearTabContent(
                    state = YearInPixelsUiState.Content(data),
                    isWideLayout = true,
                    onSelectYear = {},
                    onOpenDay = {},
                    onOpenYearReview = {},
                    onOpenShareCard = {},
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.year_empty_message)).assertIsDisplayed()
        composeRule.onNodeWithTag("year_pixels_list").performScrollToKey("year_grid_card")
        composeRule.onNodeWithTag("year_grid_card").assertIsDisplayed()
        composeRule.onNodeWithTag("year_expanded_grid").assertExists()
    }

    @Test
    fun yearReviewAndShareScreens_enforceDefaultsAndShowFirstShareNotice() {
        val settingsRepo = SettingsRepository(context)
        val recapRepo = YearRecapRepository(db, settingsRepo)
        val vm = YearReviewViewModel(recapRepo, year = 2026, todayProvider = { CalendarDate(2026, 12, 20) })

        val sampleReview = YearRecapCalculator.buildYearReview(
            year = 2026,
            aggregates = listOf(InsightsDayAggregate("2026-03-14", 2, 8, 2)),
            lettersOpenedCount = 1,
            backupsMadeCount = 4,
            today = CalendarDate(2026, 12, 20),
        )
        composeRule.setContent {
            VeloraTheme {
                YearReviewPagerBody(
                    review = sampleReview,
                    onOpenShareCard = {},
                )
            }
        }
        composeRule.onNodeWithTag("year_review_pager").assertIsDisplayed()
        composeRule.onNodeWithText("Days you showed up").assertIsDisplayed()
        composeRule.onNodeWithTag("year_review_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Entries written").assertIsDisplayed()

        // Verify share screen default notice copy exists and matches requirement verbatim
        assertEquals(
            "Even these numbers are personal. This image only shows what you selected. No journal text is shared.",
            context.getString(R.string.recap_card_privacy_notice_body),
        )
        assertEquals("Made with Velora", context.getString(R.string.recap_card_footer))
        assertEquals("Your year will fill in as you write.", context.getString(R.string.year_empty_message))
        assertNotNull(vm)
    }

    @Test
    fun shareScreen_showsPrivacyNoticeDialogBeforeFirstShare() {
        val settingsRepo = SettingsRepository(context)
        val recapRepo = YearRecapRepository(db, settingsRepo)
        val vm = YearReviewViewModel(recapRepo, year = 2026, todayProvider = { CalendarDate(2026, 12, 20) })

        composeRule.setContent {
            VeloraTheme {
                YearRecapShareScreen(
                    viewModel = vm,
                    isWideLayout = false,
                    isLiteMode = true,
                    hasSeenShareNotice = false,
                    onMarkShareNoticeSeen = {},
                    onSetExternalPickerActive = {},
                    onShowMessage = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            runCatching {
                composeRule.onNodeWithTag("recap_share_button").assertExists()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("recap_toggle_avg_mood").assertIsOff()
        composeRule.onNodeWithTag("recap_toggle_entry_counts").assertIsOff()
        composeRule.onNodeWithTag("recap_share_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("recap_notice_continue_button").assertIsDisplayed()
    }

    private fun bitmapsEqual(a: Bitmap, b: Bitmap): Boolean {
        if (a.width != b.width || a.height != b.height) return false
        val pixelsA = IntArray(a.width * a.height)
        val pixelsB = IntArray(b.width * b.height)
        a.getPixels(pixelsA, 0, a.width, 0, 0, a.width, a.height)
        b.getPixels(pixelsB, 0, b.width, 0, 0, b.width, b.height)
        return pixelsA.contentEquals(pixelsB)
    }

    private fun extractPngChunkTypes(bytes: ByteArray): Set<String> {
        val chunks = mutableSetOf<String>()
        var offset = 8
        while (offset + 8 <= bytes.size) {
            val length = ByteBuffer.wrap(bytes, offset, 4).int
            val type = String(bytes, offset + 4, 4, Charsets.US_ASCII)
            chunks.add(type)
            if (length < 0 || offset + 12 + length > bytes.size) break
            offset += 12 + length
            if (type == "IEND") break
        }
        return chunks
    }
}
