package com.slatenote.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.slatenote.app.data.NoteFilter
import com.slatenote.app.data.NoteRepository
import com.slatenote.app.data.NoteSortOrder
import com.slatenote.app.data.NoteSummary
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MainUiState(
    val notes: List<NoteSummary> = emptyList(),
    val availableTags: List<String> = emptyList(),
    val selectedTag: String? = null,
    val filter: NoteFilter = NoteFilter.ACTIVE,
    val sortOrder: NoteSortOrder = NoteSortOrder.PINNED_UPDATED_DESC,
    val searchQuery: String = "",
    val selectedIds: Set<Long> = emptySet()
) {
    val isMultiSelect: Boolean get() = selectedIds.isNotEmpty()
    val allSelectedPinned: Boolean
        get() = selectedIds.isNotEmpty() &&
            notes.filter { it.id in selectedIds }.all { it.isPinned }
}

class MainViewModel(
    private val repository: NoteRepository,
    private val searchDebounceMs: Long = SEARCH_DEBOUNCE_MS
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            fetchAndEmit(_uiState.value)
        }
    }

    fun onSearchQueryChanged(query: String) {
        if (query == _uiState.value.searchQuery) return
        val next = _uiState.value.copy(searchQuery = query)
        _uiState.value = next

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (searchDebounceMs > 0L) {
                delay(searchDebounceMs)
            }
            fetchAndEmit(next)
        }
    }

    fun cycleSortOrder() {
        val nextOrder = when (_uiState.value.sortOrder) {
            NoteSortOrder.PINNED_UPDATED_DESC -> NoteSortOrder.CREATED_DESC
            NoteSortOrder.CREATED_DESC -> NoteSortOrder.TITLE_ASC
            NoteSortOrder.TITLE_ASC -> NoteSortOrder.PINNED_UPDATED_DESC
            NoteSortOrder.UPDATED_DESC -> NoteSortOrder.PINNED_UPDATED_DESC
        }
        val next = _uiState.value.copy(sortOrder = nextOrder)
        _uiState.value = next
        refresh()
    }

    fun setFilter(filter: NoteFilter) {
        if (_uiState.value.filter == filter) return
        val next = _uiState.value.copy(
            filter = filter,
            selectedTag = null,
            selectedIds = emptySet()
        )
        _uiState.value = next
        refresh()
    }

    fun toggleTag(tag: String) {
        val nextTag = if (_uiState.value.selectedTag == tag) null else tag
        _uiState.value = _uiState.value.copy(selectedTag = nextTag)
        refresh()
    }

    fun enterSelection(noteId: Long) {
        _uiState.value = _uiState.value.copy(selectedIds = _uiState.value.selectedIds + noteId)
    }

    fun toggleSelection(noteId: Long) {
        val current = _uiState.value.selectedIds
        val updated = if (noteId in current) current - noteId else current + noteId
        _uiState.value = _uiState.value.copy(selectedIds = updated)
    }

    fun clearSelection() {
        if (_uiState.value.selectedIds.isEmpty()) return
        _uiState.value = _uiState.value.copy(selectedIds = emptySet())
    }

    fun togglePinSelected() {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        val targetPinned = !_uiState.value.allSelectedPinned
        viewModelScope.launch {
            repository.setPinnedBatch(ids, targetPinned)
            _uiState.value = _uiState.value.copy(selectedIds = emptySet())
            fetchAndEmit(_uiState.value)
        }
    }

    fun updateTagsSelected(rawTags: String) {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repository.updateTagsBatch(ids, rawTags)
            _uiState.value = _uiState.value.copy(selectedIds = emptySet())
            fetchAndEmit(_uiState.value)
        }
    }

    fun archiveSelected() {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            if (_uiState.value.filter == NoteFilter.ARCHIVED) {
                repository.unarchiveBatch(ids)
            } else {
                repository.archiveBatch(ids)
            }
            _uiState.value = _uiState.value.copy(selectedIds = emptySet())
            fetchAndEmit(_uiState.value)
        }
    }

    fun trashOrRestoreSelected() {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            if (_uiState.value.filter == NoteFilter.TRASHED) {
                repository.restoreBatch(ids)
            } else {
                repository.softDeleteBatch(ids)
            }
            _uiState.value = _uiState.value.copy(selectedIds = emptySet())
            fetchAndEmit(_uiState.value)
        }
    }

    fun deleteForeverSelected() {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repository.permanentDeleteBatch(ids)
            _uiState.value = _uiState.value.copy(selectedIds = emptySet())
            fetchAndEmit(_uiState.value)
        }
    }

    private suspend fun fetchAndEmit(snapshot: MainUiState) {
        val tags = repository.getAllDistinctTags(snapshot.filter)
        val validSelectedTag = snapshot.selectedTag?.takeIf { it in tags }
        val notes = if (snapshot.searchQuery.isBlank()) {
            repository.getSummaries(
                filter = snapshot.filter,
                tag = validSelectedTag,
                sortOrder = snapshot.sortOrder
            )
        } else {
            repository.searchFts(
                query = snapshot.searchQuery,
                filter = snapshot.filter,
                tag = validSelectedTag,
                sortOrder = snapshot.sortOrder
            )
        }
        _uiState.value = _uiState.value.copy(
            notes = notes,
            availableTags = tags,
            selectedTag = validSelectedTag
        )
    }

    class Factory(private val repository: NoteRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository) as T
        }
    }

    companion object {
        const val SEARCH_DEBOUNCE_MS = 150L
    }
}
