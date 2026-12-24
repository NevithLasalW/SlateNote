package com.slatenote.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.slatenote.app.data.NoteRepository
import com.slatenote.app.editor.EditorSnapshot
import com.slatenote.app.editor.TextStatsCalculator
import com.slatenote.app.editor.UndoManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class SaveStatus {
    SAVED,
    SAVING,
    UNSAVED
}

data class EditorUiState(
    val noteId: Long = -1L,
    val title: String = "",
    val body: String = "",
    val tags: String = "",
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isTrashed: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val saveStatus: SaveStatus = SaveStatus.SAVED,
    val wordCount: Int = 0,
    val charCount: Int = 0,
    val isLoaded: Boolean = false
)

class EditorViewModel(
    private val repository: NoteRepository,
    private val autoSaveDebounceMs: Long = AUTO_SAVE_DEBOUNCE_MS
) : ViewModel() {

    private val undoManager = UndoManager()
    private val saveMutex = Mutex()
    private val persistScope = CoroutineScope(Dispatchers.IO)

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private var autoSaveJob: Job? = null
    private var isDirty = false
    private var isDiscarded = false

    fun load(
        noteId: Long,
        sharedTitle: String = "",
        sharedBody: String = ""
    ) {
        if (_uiState.value.isLoaded) return

        if (noteId <= 0L) {
            val stats = TextStatsCalculator.compute(sharedBody)
            undoManager.reset(EditorSnapshot(sharedTitle, sharedBody, "", sharedBody.length))
            val hasSharedContent = sharedTitle.isNotBlank() || sharedBody.isNotBlank()
            isDirty = hasSharedContent
            _uiState.value = EditorUiState(
                noteId = -1L,
                title = sharedTitle,
                body = sharedBody,
                tags = "",
                canUndo = undoManager.canUndo,
                canRedo = undoManager.canRedo,
                saveStatus = if (hasSharedContent) SaveStatus.SAVING else SaveStatus.SAVED,
                wordCount = stats.words,
                charCount = stats.chars,
                isLoaded = true
            )
            if (hasSharedContent) {
                scheduleAutoSave()
            }
            return
        }

        viewModelScope.launch {
            val detail = repository.getById(noteId)
            if (detail != null) {
                val stats = TextStatsCalculator.compute(detail.body)
                undoManager.reset(EditorSnapshot(detail.title, detail.body, detail.tags, detail.body.length))
                _uiState.value = EditorUiState(
                    noteId = detail.id,
                    title = detail.title,
                    body = detail.body,
                    tags = detail.tags,
                    isPinned = detail.isPinned,
                    isArchived = detail.isArchived,
                    isTrashed = detail.isTrashed,
                    canUndo = undoManager.canUndo,
                    canRedo = undoManager.canRedo,
                    saveStatus = SaveStatus.SAVED,
                    wordCount = stats.words,
                    charCount = stats.chars,
                    isLoaded = true
                )
            } else {
                undoManager.reset(EditorSnapshot("", "", "", 0))
                _uiState.value = EditorUiState(isLoaded = true)
            }
        }
    }

    fun onContentChanged(
        title: String,
        body: String,
        tags: String,
        bodyCursor: Int,
        forceUndoBoundary: Boolean = false
    ) {
        if (!_uiState.value.isLoaded || isDiscarded) return
        val current = _uiState.value
        if (current.title == title && current.body == body && current.tags == tags) return

        undoManager.recordEdit(
            EditorSnapshot(title = title, body = body, tags = tags, bodyCursor = bodyCursor),
            forceBoundary = forceUndoBoundary
        )
        val stats = TextStatsCalculator.compute(body)
        isDirty = true

        _uiState.value = current.copy(
            title = title,
            body = body,
            tags = tags,
            canUndo = undoManager.canUndo,
            canRedo = undoManager.canRedo,
            saveStatus = SaveStatus.SAVING,
            wordCount = stats.words,
            charCount = stats.chars
        )
        scheduleAutoSave()
    }

    fun undo(): EditorSnapshot? {
        val snap = undoManager.undo() ?: return null
        applyUndoRedoSnapshot(snap)
        return snap
    }

    fun redo(): EditorSnapshot? {
        val snap = undoManager.redo() ?: return null
        applyUndoRedoSnapshot(snap)
        return snap
    }

    fun togglePin() {
        val current = _uiState.value
        if (!current.isLoaded) return
        _uiState.value = current.copy(isPinned = !current.isPinned, saveStatus = SaveStatus.SAVING)
        isDirty = true
        scheduleAutoSave()
    }

    fun flushSaveAsync(discardIfBlank: Boolean = false) {
        if (!_uiState.value.isLoaded || isDiscarded) return
        autoSaveJob?.cancel()
        persistScope.launch {
            withContext(NonCancellable) {
                persistNow(discardIfBlank = discardIfBlank)
            }
        }
    }

    suspend fun ensureNoteIdForDrawing(title: String, body: String, tags: String): Long {
        autoSaveJob?.cancel()
        return saveMutex.withLock {
            val state = _uiState.value
            if (state.noteId > 0L) {
                state.noteId
            } else {
                val createdId = repository.create(
                    title = title,
                    body = body,
                    tags = tags,
                    isPinned = state.isPinned
                )
                isDirty = false
                _uiState.value = state.copy(
                    noteId = createdId,
                    title = title,
                    body = body,
                    tags = tags,
                    saveStatus = SaveStatus.SAVED
                )
                createdId
            }
        }
    }

    suspend fun archiveAndClose() {
        autoSaveJob?.cancel()
        persistNow(discardIfBlank = true)
        val id = _uiState.value.noteId
        if (id > 0L) {
            repository.archive(id)
        }
    }

    suspend fun trashAndClose() {
        autoSaveJob?.cancel()
        isDiscarded = true
        val id = _uiState.value.noteId
        if (id > 0L) {
            repository.softDelete(id)
        }
    }

    private fun applyUndoRedoSnapshot(snap: EditorSnapshot) {
        val stats = TextStatsCalculator.compute(snap.body)
        isDirty = true
        _uiState.value = _uiState.value.copy(
            title = snap.title,
            body = snap.body,
            tags = snap.tags,
            canUndo = undoManager.canUndo,
            canRedo = undoManager.canRedo,
            saveStatus = SaveStatus.SAVING,
            wordCount = stats.words,
            charCount = stats.chars
        )
        scheduleAutoSave()
    }

    private fun scheduleAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            if (autoSaveDebounceMs > 0L) {
                delay(autoSaveDebounceMs)
            }
            persistNow(discardIfBlank = false)
        }
    }

    private suspend fun persistNow(discardIfBlank: Boolean) {
        saveMutex.withLock {
            val state = _uiState.value
            if (!state.isLoaded || isDiscarded) return

            val isBlank = state.title.isBlank() && state.body.isBlank() && state.tags.isBlank()
            if (isBlank) {
                if (discardIfBlank && state.noteId > 0L) {
                    repository.permanentDelete(state.noteId)
                    _uiState.value = state.copy(noteId = -1L, saveStatus = SaveStatus.SAVED)
                    isDirty = false
                } else {
                    _uiState.value = state.copy(saveStatus = SaveStatus.SAVED)
                    isDirty = false
                }
                return
            }

            if (!isDirty && state.noteId > 0L) {
                _uiState.value = state.copy(saveStatus = SaveStatus.SAVED)
                return
            }

            val savedId = if (state.noteId <= 0L) {
                repository.create(
                    title = state.title,
                    body = state.body,
                    tags = state.tags,
                    isPinned = state.isPinned
                )
            } else {
                repository.update(
                    id = state.noteId,
                    title = state.title,
                    body = state.body,
                    tags = state.tags,
                    isPinned = state.isPinned
                )
                state.noteId
            }

            isDirty = false
            _uiState.value = _uiState.value.copy(
                noteId = savedId,
                saveStatus = SaveStatus.SAVED
            )
        }
    }

    class Factory(private val repository: NoteRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return EditorViewModel(repository) as T
        }
    }

    companion object {
        const val AUTO_SAVE_DEBOUNCE_MS = 500L
    }
}
