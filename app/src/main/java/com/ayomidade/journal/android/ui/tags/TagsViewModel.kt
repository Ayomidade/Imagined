package com.ayomidade.journal.android.ui.tags

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.model.TagRenameResult
import com.ayomidade.journal.android.model.TagSort
import com.ayomidade.journal.android.model.TagWithCount
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TagsUiState(
    val tags: List<TagWithCount> = emptyList(),
    val sort: TagSort = TagSort.NAME,
    val isLoading: Boolean = true,
)

sealed interface TagActionEvent {
    data class Message(val messageRes: Int) : TagActionEvent
    data class RenameConflict(val source: TagWithCount, val target: TagWithCount) : TagActionEvent
    data object RenameSucceeded : TagActionEvent
    data object RenameInvalid : TagActionEvent
}

class TagsViewModel(
    private val repository: JournalRepository,
) : ViewModel() {

    private val sortFlow = MutableStateFlow(TagSort.NAME)
    private val _events = MutableSharedFlow<TagActionEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<TagActionEvent> = _events.asSharedFlow()

    val uiState: StateFlow<TagsUiState> = combine(
        repository.observeTagsWithCounts(),
        sortFlow,
    ) { tags, sort ->
        val sorted = when (sort) {
            TagSort.NAME -> tags.sortedBy { it.normalizedName }
            TagSort.COUNT -> tags.sortedWith(
                compareByDescending<TagWithCount> { it.entryCount }.thenBy { it.normalizedName },
            )
        }
        TagsUiState(tags = sorted, sort = sort, isLoading = false)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = TagsUiState(),
    )

    fun setSort(sort: TagSort) {
        sortFlow.value = sort
    }

    fun renameTag(tag: TagWithCount, newName: String) {
        viewModelScope.launch {
            when (val result = repository.renameTag(tag.id, newName)) {
                TagRenameResult.Renamed -> {
                    _events.tryEmit(TagActionEvent.RenameSucceeded)
                    _events.tryEmit(TagActionEvent.Message(R.string.tags_renamed_snackbar))
                }
                TagRenameResult.InvalidName -> {
                    _events.tryEmit(TagActionEvent.RenameInvalid)
                }
                TagRenameResult.NotFound -> {
                    _events.tryEmit(TagActionEvent.RenameSucceeded)
                }
                is TagRenameResult.Conflict -> {
                    _events.tryEmit(TagActionEvent.RenameConflict(source = tag, target = result.existingTag))
                }
            }
        }
    }

    fun mergeTags(sourceTagId: Long, targetTagId: Long) {
        viewModelScope.launch {
            repository.mergeTags(sourceTagId, targetTagId)
            _events.tryEmit(TagActionEvent.Message(R.string.tags_merged_snackbar))
        }
    }

    fun deleteTag(tagId: Long) {
        viewModelScope.launch {
            repository.deleteTag(tagId)
            _events.tryEmit(TagActionEvent.Message(R.string.tags_deleted_snackbar))
        }
    }

    companion object {
        fun factory(repository: JournalRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { TagsViewModel(repository) }
        }
    }
}
