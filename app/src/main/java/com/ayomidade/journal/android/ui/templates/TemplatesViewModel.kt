package com.ayomidade.journal.android.ui.templates

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ayomidade.journal.android.data.local.TemplateRepository
import com.ayomidade.journal.android.model.JournalTemplate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TemplatesViewModel(
    private val templateRepository: TemplateRepository,
) : ViewModel() {

    val templates: StateFlow<List<JournalTemplate>> = templateRepository.observeTemplates()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    fun saveTemplate(editingId: Long?, name: String, body: String, onSaved: () -> Unit) {
        viewModelScope.launch {
            val ok = if (editingId == null) {
                templateRepository.createTemplate(name, body) != null
            } else {
                templateRepository.updateTemplate(editingId, name, body)
            }
            if (ok) onSaved()
        }
    }

    fun deleteTemplate(id: Long, onDeleted: () -> Unit) {
        viewModelScope.launch {
            templateRepository.deleteTemplate(id)
            onDeleted()
        }
    }

    fun moveTemplate(fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            templateRepository.moveTemplate(fromIndex, toIndex)
        }
    }

    class Factory(
        private val templateRepository: TemplateRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TemplatesViewModel(templateRepository) as T
        }
    }
}
