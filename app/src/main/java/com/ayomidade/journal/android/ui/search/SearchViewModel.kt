package com.ayomidade.journal.android.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.DateRangePreset
import com.ayomidade.journal.android.model.EntryAttachmentCounts
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.SearchCursor
import com.ayomidade.journal.android.model.SearchFilters
import com.ayomidade.journal.android.model.SearchSort
import com.ayomidade.journal.android.model.TagMatchMode
import com.ayomidade.journal.android.model.TagWithCount
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class SearchUiState(
    val query: String = "",
    val filters: SearchFilters = SearchFilters(),
    val sort: SearchSort = SearchSort.NEWEST,
    val results: List<JournalEntry> = emptyList(),
    val attachmentCounts: Map<Long, EntryAttachmentCounts> = emptyMap(),
    val totalCount: Int = 0,
    val nextCursor: SearchCursor? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val availableTags: List<TagWithCount> = emptyList(),
    val selectedEntryId: Long? = null,
    val selectedEntry: JournalEntry? = null,
    val selectedEntryAttachments: List<Attachment> = emptyList(),
) {
    val hasActiveCriteria: Boolean
        get() = query.isNotBlank() || !filters.isEmpty

    val hasMore: Boolean
        get() = nextCursor != null

    val highlightTokens: List<String>
        get() = JournalRepository.extractSearchTokens(query)
}

/**
 * In-memory search state surviving rotation and tab switches.
 * Never persists search queries, recent searches, or suggestions to disk.
 * All state is cleared when [resetOnLock] is called on app lock.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModel(
    private val repositoryProvider: () -> JournalRepository,
    private val attachmentRepositoryProvider: () -> AttachmentRepository,
    private val todayProvider: () -> CalendarDate = CalendarDate::today,
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    private val pageSize: Int = JournalRepository.DEFAULT_SEARCH_PAGE_SIZE,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val selectedEntryIdFlow = MutableStateFlow<Long?>(null)
    private var activeJob: Job? = null
    private var searchJob: Job? = null
    private var loadMoreJob: Job? = null
    private var hasObservedTags: Boolean = false

    fun activate() {
        if (activeJob != null) return
        val repository = repositoryProvider()
        val attachmentRepository = attachmentRepositoryProvider()
        hasObservedTags = false

        activeJob = viewModelScope.launch {
            launch {
                repository.observeTagsWithCounts().collect { tags ->
                    val knownKeys = tags.mapTo(HashSet(tags.size * 2)) { it.normalizedName }
                    val shouldRefresh = hasObservedTags
                    hasObservedTags = true
                    _uiState.update { current ->
                        val prunedTags = if (shouldRefresh && current.filters.normalizedTags.isNotEmpty()) {
                            current.filters.normalizedTags.filterTo(LinkedHashSet()) { it in knownKeys }
                        } else {
                            current.filters.normalizedTags
                        }
                        current.copy(
                            availableTags = tags,
                            filters = current.filters.copy(normalizedTags = prunedTags),
                        )
                    }
                    if (shouldRefresh && _uiState.value.hasActiveCriteria) {
                        scheduleSearch(immediate = true)
                    }
                }
            }
            launch {
                repository.observeEntryCount()
                    .drop(1)
                    .collect {
                        if (_uiState.value.hasActiveCriteria) {
                            scheduleSearch(immediate = true)
                        }
                    }
            }
            launch {
                selectedEntryIdFlow.flatMapLatest { id ->
                    if (id == null) flowOf(emptyList()) else attachmentRepository.observeActiveForEntry(id)
                }.collect { attachments ->
                    _uiState.update { it.copy(selectedEntryAttachments = attachments) }
                }
            }
        }

        if (_uiState.value.hasActiveCriteria) {
            scheduleSearch(immediate = true)
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query) }
        scheduleSearch(immediate = false)
    }

    fun clearQuery() {
        if (_uiState.value.query.isEmpty()) return
        _uiState.update { it.copy(query = "") }
        scheduleSearch(immediate = true)
    }

    fun toggleTag(normalizedOrRawTag: String) {
        val key = normalizedOrRawTag.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) return
        _uiState.update { current ->
            val next = LinkedHashSet(current.filters.normalizedTags)
            if (!next.add(key)) {
                next.remove(key)
            }
            current.copy(filters = current.filters.copy(normalizedTags = next))
        }
        scheduleSearch(immediate = true)
    }

    fun setTagMatchMode(mode: TagMatchMode) {
        if (_uiState.value.filters.tagMatchMode == mode) return
        _uiState.update { it.copy(filters = it.filters.copy(tagMatchMode = mode)) }
        if (_uiState.value.filters.normalizedTags.isNotEmpty()) {
            scheduleSearch(immediate = true)
        }
    }

    fun setMoodRange(minMood: Int?, maxMood: Int?) {
        val cleanMin = minMood?.coerceIn(1, 5)
        val cleanMax = maxMood?.coerceIn(1, 5)
        val (lo, hi) = if (cleanMin != null && cleanMax != null && cleanMin > cleanMax) {
            cleanMax to cleanMin
        } else {
            cleanMin to cleanMax
        }
        _uiState.update { current ->
            current.copy(filters = current.filters.copy(minMood = lo, maxMood = hi))
        }
        scheduleSearch(immediate = true)
    }

    fun setDatePreset(preset: DateRangePreset?) {
        val today = todayProvider()
        val (start, end) = when (preset) {
            DateRangePreset.LAST_7_DAYS -> today.minusDays(6) to today
            DateRangePreset.LAST_30_DAYS -> today.minusDays(29) to today
            DateRangePreset.THIS_YEAR -> today.firstDayOfYear() to today
            DateRangePreset.CUSTOM -> _uiState.value.filters.startDate to _uiState.value.filters.endDate
            null -> null to null
        }
        _uiState.update { current ->
            current.copy(
                filters = current.filters.copy(
                    datePreset = preset,
                    startDate = start,
                    endDate = end,
                ),
            )
        }
        scheduleSearch(immediate = true)
    }

    fun setCustomDateRange(startDate: CalendarDate?, endDate: CalendarDate?) {
        val (lo, hi) = if (startDate != null && endDate != null && startDate > endDate) {
            endDate to startDate
        } else {
            startDate to endDate
        }
        _uiState.update { current ->
            current.copy(
                filters = current.filters.copy(
                    datePreset = if (lo != null || hi != null) DateRangePreset.CUSTOM else null,
                    startDate = lo,
                    endDate = hi,
                ),
            )
        }
        scheduleSearch(immediate = true)
    }

    fun toggleHasPhotos() {
        _uiState.update { current ->
            current.copy(filters = current.filters.copy(hasPhotos = !current.filters.hasPhotos))
        }
        scheduleSearch(immediate = true)
    }

    fun toggleHasVoiceNotes() {
        _uiState.update { current ->
            current.copy(filters = current.filters.copy(hasVoiceNotes = !current.filters.hasVoiceNotes))
        }
        scheduleSearch(immediate = true)
    }

    fun setSort(sort: SearchSort) {
        if (_uiState.value.sort == sort) return
        _uiState.update { it.copy(sort = sort) }
        if (_uiState.value.hasActiveCriteria) {
            scheduleSearch(immediate = true)
        }
    }

    fun openWithTag(tagName: String) {
        val key = tagName.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) return
        selectedEntryIdFlow.value = null
        _uiState.update { current ->
            current.copy(
                query = "",
                filters = SearchFilters(
                    normalizedTags = setOf(key),
                    tagMatchMode = TagMatchMode.ANY,
                ),
                selectedEntryId = null,
                selectedEntry = null,
                selectedEntryAttachments = emptyList(),
            )
        }
        scheduleSearch(immediate = true)
    }

    fun clearAll() {
        searchJob?.cancel()
        loadMoreJob?.cancel()
        selectedEntryIdFlow.value = null
        _uiState.update { current ->
            SearchUiState(
                sort = current.sort,
                availableTags = current.availableTags,
            )
        }
    }

    fun refreshIfActive() {
        if (_uiState.value.hasActiveCriteria && activeJob != null) {
            scheduleSearch(immediate = true)
        }
    }

    fun selectEntry(entryId: Long?) {
        selectedEntryIdFlow.value = entryId
        _uiState.update { current ->
            val found = entryId?.let { id -> current.results.firstOrNull { it.id == id } }
            current.copy(
                selectedEntryId = found?.id,
                selectedEntry = found,
                selectedEntryAttachments = if (found == null) emptyList() else current.selectedEntryAttachments,
            )
        }
    }

    fun loadNextPage() {
        val snapshot = _uiState.value
        val cursor = snapshot.nextCursor ?: return
        if (snapshot.isLoading || snapshot.isLoadingMore || activeJob == null) return

        loadMoreJob?.cancel()
        _uiState.update { it.copy(isLoadingMore = true) }
        loadMoreJob = viewModelScope.launch {
            val repository = repositoryProvider()
            val page = repository.searchFiltered(
                rawQuery = snapshot.query,
                filters = snapshot.filters,
                sort = snapshot.sort,
                cursor = cursor,
                pageSize = pageSize,
                includeTotalCount = false,
            )
            _uiState.update { current ->
                if (current.query != snapshot.query ||
                    current.filters != snapshot.filters ||
                    current.sort != snapshot.sort
                ) {
                    current.copy(isLoadingMore = false)
                } else {
                    val existingIds = current.results.mapTo(HashSet(current.results.size)) { it.id }
                    val appended = page.items.filter { it.id !in existingIds }
                    current.copy(
                        results = current.results + appended,
                        attachmentCounts = current.attachmentCounts + page.attachmentCounts,
                        nextCursor = page.nextCursor,
                        isLoadingMore = false,
                    )
                }
            }
        }
    }

    fun resetOnLock() {
        activeJob?.cancel()
        activeJob = null
        searchJob?.cancel()
        searchJob = null
        loadMoreJob?.cancel()
        loadMoreJob = null
        hasObservedTags = false
        selectedEntryIdFlow.value = null
        _uiState.value = SearchUiState()
    }

    private fun scheduleSearch(immediate: Boolean) {
        searchJob?.cancel()
        loadMoreJob?.cancel()

        val snapshot = _uiState.value
        if (!snapshot.hasActiveCriteria) {
            selectedEntryIdFlow.value = null
            _uiState.update { current ->
                current.copy(
                    results = emptyList(),
                    attachmentCounts = emptyMap(),
                    totalCount = 0,
                    nextCursor = null,
                    isLoading = false,
                    isLoadingMore = false,
                    selectedEntryId = null,
                    selectedEntry = null,
                    selectedEntryAttachments = emptyList(),
                )
            }
            return
        }

        if (activeJob == null) return

        _uiState.update { it.copy(isLoading = true, isLoadingMore = false) }
        searchJob = viewModelScope.launch {
            if (!immediate && debounceMs > 0L) {
                delay(debounceMs)
            }
            val latest = _uiState.value
            if (!latest.hasActiveCriteria) {
                _uiState.update { it.copy(isLoading = false) }
                return@launch
            }
            val repository = repositoryProvider()
            val page = repository.searchFiltered(
                rawQuery = latest.query,
                filters = latest.filters,
                sort = latest.sort,
                cursor = null,
                pageSize = pageSize,
                includeTotalCount = true,
            )
            _uiState.update { current ->
                if (current.query != latest.query ||
                    current.filters != latest.filters ||
                    current.sort != latest.sort
                ) {
                    current
                } else {
                    val resolvedSelected = current.selectedEntryId?.let { id ->
                        page.items.firstOrNull { it.id == id }
                    }
                    if (resolvedSelected == null && current.selectedEntryId != null) {
                        selectedEntryIdFlow.value = null
                    }
                    current.copy(
                        results = page.items,
                        attachmentCounts = page.attachmentCounts,
                        totalCount = page.totalCount ?: page.items.size,
                        nextCursor = page.nextCursor,
                        isLoading = false,
                        isLoadingMore = false,
                        selectedEntry = resolvedSelected,
                        selectedEntryId = resolvedSelected?.id,
                        selectedEntryAttachments = if (resolvedSelected == null) {
                            emptyList()
                        } else {
                            current.selectedEntryAttachments
                        },
                    )
                }
            }
        }
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 250L

        fun factory(
            repositoryProvider: () -> JournalRepository,
            attachmentRepositoryProvider: () -> AttachmentRepository,
            todayProvider: () -> CalendarDate = CalendarDate::today,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                SearchViewModel(
                    repositoryProvider = repositoryProvider,
                    attachmentRepositoryProvider = attachmentRepositoryProvider,
                    todayProvider = todayProvider,
                )
            }
        }
    }
}
