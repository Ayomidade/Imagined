package com.ayomidade.journal.android.state

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.DateRangePreset
import com.ayomidade.journal.android.model.JournalYearMonth
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.SearchSort
import com.ayomidade.journal.android.model.WeekStart
import com.ayomidade.journal.android.ui.calendar.CalendarViewModel
import com.ayomidade.journal.android.ui.search.SearchViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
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
import java.util.UUID
import java.util.concurrent.Executors

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class LockClearAndPrivacyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var database: JournalDatabase
    private lateinit var repository: JournalRepository
    private lateinit var attachmentRepository: AttachmentRepository
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var dataStoreFile: File
    private lateinit var dataStoreScope: CoroutineScope

    private val mainExecutor = Executors.newSingleThreadExecutor()
    private val mainDispatcher = mainExecutor.asCoroutineDispatcher()
    private val fixedToday = CalendarDate(2026, 12, 17)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Dispatchers.setMain(mainDispatcher)
        database = JournalDatabase.buildInMemory(context)
        repository = JournalRepository(database, ioDispatcher = Dispatchers.Unconfined)
        val mediaKeyManager = MediaKeyManager(
            context = context,
            wrapKey = { plain, _ -> plain.copyOf() },
            unwrapKey = { payload, _ -> payload.copyOf() },
        )
        val mediaStore = MediaStore(context, mediaKeyManager)
        val bitmapCache = MediaBitmapCache(mediaStore, ioDispatcher = Dispatchers.Unconfined, maxCacheBytes = 1024)
        attachmentRepository = AttachmentRepository(context, database, mediaStore, bitmapCache, Dispatchers.Unconfined)
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        dataStoreFile = File(tempFolder.root, "settings_${UUID.randomUUID()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = dataStoreScope) { dataStoreFile }
        settingsRepository = SettingsRepository(dataStore)
    }

    @After
    fun tearDown() {
        database.close()
        dataStoreScope.cancel()
        Dispatchers.resetMain()
        mainExecutor.shutdownNow()
    }

    @Test
    fun calendarViewModel_preservesStateAcrossReactivationAndClearsOnLock() = runBlocking {
        val entryDate = CalendarDate(2026, 10, 4)
        val entryId = repository.createEntry("Autumn tea", "Warm cup", Mood.GOOD, entryDate, listOf("Calm"))

        val vm = CalendarViewModel(
            repositoryProvider = { repository },
            attachmentRepositoryProvider = { attachmentRepository },
            settingsRepositoryProvider = { settingsRepository },
            todayProvider = { fixedToday },
        )
        vm.activate()
        vm.selectDate(entryDate)
        withTimeout(5_000L) {
            vm.uiState.first {
                it.displayedMonth == JournalYearMonth(2026, 10) &&
                    it.selectedDayEntries.size == 1 &&
                    it.monthSummariesCache.containsKey(JournalYearMonth(2026, 10))
            }
        }
        vm.selectEntry(entryId)
        assertNotNull(vm.uiState.value.selectedEntry)

        // Simulating configuration change re-invoking activate while unlocked keeps state.
        vm.activate()
        assertEquals(JournalYearMonth(2026, 10), vm.uiState.value.displayedMonth)
        assertEquals(entryDate, vm.uiState.value.selectedDate)
        assertEquals(entryId, vm.uiState.value.selectedEntry?.id)

        // Locking clears transient state and cached summaries.
        vm.resetOnLock()
        val locked = vm.uiState.value
        assertEquals(fixedToday.toYearMonth(), locked.displayedMonth)
        assertNull(locked.selectedDate)
        assertNull(locked.selectedEntry)
        assertTrue(locked.selectedDayEntries.isEmpty())
        assertTrue(locked.monthSummariesCache.isEmpty())
    }

    @Test
    fun searchViewModel_preservesStateAcrossReactivationAndClearsOnLock() = runBlocking {
        repository.createEntry("Garden walk", "Lavender bloomed", Mood.BRIGHT, CalendarDate(2026, 12, 12), listOf("Nature"))

        val vm = SearchViewModel(
            repositoryProvider = { repository },
            attachmentRepositoryProvider = { attachmentRepository },
            todayProvider = { fixedToday },
            debounceMs = 20L,
        )
        vm.activate()
        vm.onQueryChange("lavender")
        vm.toggleTag("nature")
        vm.setMoodRange(4, 5)
        vm.setDatePreset(DateRangePreset.LAST_7_DAYS)
        vm.setSort(SearchSort.OLDEST)

        withTimeout(5_000L) {
            vm.uiState.first { !it.isLoading && it.totalCount == 1 && it.results.size == 1 }
        }

        // Re-activating (e.g. after rotation) retains query, filters, and results.
        vm.activate()
        assertEquals("lavender", vm.uiState.value.query)
        assertFalse(vm.uiState.value.filters.isEmpty)
        assertEquals(SearchSort.OLDEST, vm.uiState.value.sort)
        assertEquals(1, vm.uiState.value.results.size)

        // Locking clears everything.
        vm.resetOnLock()
        val locked = vm.uiState.value
        assertEquals("", locked.query)
        assertTrue(locked.filters.isEmpty)
        assertEquals(SearchSort.NEWEST, locked.sort)
        assertTrue(locked.results.isEmpty())
        assertEquals(0, locked.totalCount)
        assertNull(locked.nextCursor)
        assertNull(locked.selectedEntry)
    }

    @Test
    fun searchQueries_areNeverWrittenToDisk() = runBlocking {
        repository.createEntry("Quiet evening", "Reading a novel", Mood.GOOD, CalendarDate(2026, 12, 15), emptyList())

        val roots = listOf(
            context.filesDir,
            context.noBackupFilesDir,
            context.cacheDir,
            File(context.applicationInfo.dataDir, "shared_prefs"),
        )
        val beforeFiles = snapshotFilePaths(roots)

        val sentinel = "xylophone_secret_98765"
        val vm = SearchViewModel(
            repositoryProvider = { repository },
            attachmentRepositoryProvider = { attachmentRepository },
            todayProvider = { fixedToday },
            debounceMs = 10L,
        )
        vm.activate()
        vm.onQueryChange(sentinel)
        withTimeout(5_000L) { vm.uiState.first { !it.isLoading && it.query == sentinel } }
        vm.onQueryChange("reading $sentinel")
        withTimeout(5_000L) { vm.uiState.first { !it.isLoading && it.query == "reading $sentinel" } }
        vm.resetOnLock()

        val afterFiles = snapshotFilePaths(roots)
        assertEquals("Search must not create files on disk", beforeFiles, afterFiles)

        val sentinelBytes = sentinel.toByteArray(Charsets.UTF_8)
        for (path in afterFiles) {
            val file = File(path)
            if (file.isFile && file.canRead()) {
                assertFalse("Sentinel leaked into $path", containsBytes(file.readBytes(), sentinelBytes))
            }
        }
        if (dataStoreFile.exists()) {
            assertFalse("Sentinel leaked into DataStore", containsBytes(dataStoreFile.readBytes(), sentinelBytes))
        }

        // Verify no non-virtual SQLite table holds the sentinel.
        val db = database.openHelper.readableDatabase
        val tables = mutableListOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'").use { c ->
            while (c.moveToNext()) {
                tables.add(c.getString(0))
            }
        }
        for (table in tables) {
            db.query("SELECT * FROM `$table`").use { c ->
                while (c.moveToNext()) {
                    for (col in 0 until c.columnCount) {
                        val value = runCatching { c.getString(col) }.getOrNull()
                        assertFalse(
                            "Sentinel leaked into table $table",
                            value?.contains(sentinel) == true,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun settingsRepository_weekStartDefaultsToMondayAndPersists() = runBlocking {
        assertEquals(WeekStart.MONDAY, settingsRepository.settings.first().weekStart)
        settingsRepository.setWeekStart(WeekStart.SUNDAY)
        assertEquals(WeekStart.SUNDAY, settingsRepository.settings.first().weekStart)
        settingsRepository.setWeekStart(WeekStart.MONDAY)
        assertEquals(WeekStart.MONDAY, settingsRepository.settings.first().weekStart)
    }

    private fun snapshotFilePaths(roots: List<File>): Set<String> {
        val paths = LinkedHashSet<String>()
        for (root in roots) {
            if (!root.exists()) continue
            root.walkTopDown().filter { it.isFile }.forEach { paths.add(it.absolutePath) }
        }
        return paths
    }

    private fun containsBytes(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty() || haystack.size < needle.size) return false
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return true
        }
        return false
    }
}
