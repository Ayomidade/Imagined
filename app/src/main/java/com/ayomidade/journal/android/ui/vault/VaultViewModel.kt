package com.ayomidade.journal.android.ui.vault

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.model.EntryAttachmentCounts
import com.ayomidade.journal.android.model.EntryVisibilityFilter
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.security.PinCheckResult
import com.ayomidade.journal.android.security.PrivateVaultManager
import com.ayomidade.journal.android.security.VaultChangePinResult
import com.ayomidade.journal.android.security.VaultPinSetupResult
import com.ayomidade.journal.android.security.VaultState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class VaultListUiState(
    val entries: List<JournalEntry> = emptyList(),
    val attachmentCounts: Map<Long, EntryAttachmentCounts> = emptyMap(),
    val searchQuery: String = "",
    val isSearching: Boolean = false,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class VaultViewModel(
    private val vaultManager: PrivateVaultManager,
    private val journalRepository: JournalRepository,
    private val attachmentRepository: AttachmentRepository,
) : ViewModel() {

    val vaultState: StateFlow<VaultState> = vaultManager.state

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _refreshTick = MutableStateFlow(0)

    private val hiddenEntries = vaultState.flatMapLatest { state ->
        if (state is VaultState.Unlocked) {
            journalRepository.observeHiddenEntries()
        } else {
            flowOf(emptyList())
        }
    }

    private val hiddenAttachmentCounts = vaultState.flatMapLatest { state ->
        if (state is VaultState.Unlocked) {
            attachmentRepository.observeHiddenEntryAttachmentCounts()
        } else {
            flowOf(emptyMap())
        }
    }

    private val searchResults = combine(
        vaultState,
        _searchQuery.debounce(180L).distinctUntilChanged(),
        _refreshTick,
    ) { state, query, _ ->
        (state is VaultState.Unlocked) to query.trim()
    }.flatMapLatest { (unlocked, trimmed) ->
        if (!unlocked || trimmed.isEmpty()) {
            flowOf<Pair<List<JournalEntry>?, Map<Long, EntryAttachmentCounts>>?>(null)
        } else {
            flow {
                val page = journalRepository.searchFiltered(
                    rawQuery = trimmed,
                    visibility = EntryVisibilityFilter.HIDDEN_ONLY,
                    pageSize = 200,
                    includeTotalCount = false,
                )
                emit(page.items to page.attachmentCounts)
            }
        }
    }

    val listState: StateFlow<VaultListUiState> = combine(
        vaultState,
        hiddenEntries,
        hiddenAttachmentCounts,
        _searchQuery,
        searchResults,
    ) { state, allHidden, counts, query, results ->
        if (state !is VaultState.Unlocked) {
            VaultListUiState()
        } else if (query.isBlank()) {
            VaultListUiState(
                entries = allHidden,
                attachmentCounts = counts,
                searchQuery = query,
                isSearching = false,
            )
        } else if (results == null) {
            VaultListUiState(
                entries = allHidden.filter { entry ->
                    entry.title.contains(query, ignoreCase = true) ||
                        entry.body.contains(query, ignoreCase = true) ||
                        entry.tags.any { it.contains(query, ignoreCase = true) }
                },
                attachmentCounts = counts,
                searchQuery = query,
                isSearching = true,
            )
        } else {
            VaultListUiState(
                entries = results.first.orEmpty(),
                attachmentCounts = results.second,
                searchQuery = query,
                isSearching = false,
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = VaultListUiState(),
    )

    init {
        viewModelScope.launch {
            vaultState.collect { state ->
                if (state !is VaultState.Unlocked && _searchQuery.value.isNotEmpty()) {
                    _searchQuery.value = ""
                }
            }
        }
    }

    fun onSearchQueryChange(value: String) {
        _searchQuery.value = value
    }

    fun clearSearch() {
        _searchQuery.value = ""
    }

    fun refresh() {
        _refreshTick.value += 1
        viewModelScope.launch {
            val hasHidden = journalRepository.countHiddenEntries() > 0
            vaultManager.refreshState(hasHidden)
        }
    }

    suspend fun setupPin(
        newPin: CharArray,
        matchesMainPin: suspend (CharArray) -> Boolean,
    ): VaultPinSetupResult = vaultManager.setupVaultPin(newPin, matchesMainPin)

    suspend fun unlock(pin: CharArray): PinCheckResult = vaultManager.unlock(pin)

    suspend fun verifyVaultPin(pin: CharArray): PinCheckResult =
        vaultManager.verifyVaultPinForSensitiveAction(pin)

    suspend fun changeVaultPin(
        currentPin: CharArray,
        newPin: CharArray,
        matchesMainPin: suspend (CharArray) -> Boolean,
    ): VaultChangePinResult = vaultManager.changeVaultPin(currentPin, newPin, matchesMainPin)

    suspend fun refreshLockoutCountdown() {
        vaultManager.refreshLockoutCountdown()
    }

    fun lock() {
        _searchQuery.value = ""
        vaultManager.lock()
    }

    suspend fun wipeAllHiddenEntries(): Int {
        _searchQuery.value = ""
        val deleted = journalRepository.deleteAllHiddenEntries()
        vaultManager.removeVaultPin()
        return deleted
    }

    companion object {
        fun factory(
            vaultManager: PrivateVaultManager,
            journalRepository: JournalRepository,
            attachmentRepository: AttachmentRepository,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                VaultViewModel(vaultManager, journalRepository, attachmentRepository)
            }
        }
    }
}
