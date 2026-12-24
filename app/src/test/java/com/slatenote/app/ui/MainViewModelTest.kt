package com.slatenote.app.ui

import com.slatenote.app.data.NoteFilter
import com.slatenote.app.data.NoteRepository
import com.slatenote.app.data.NoteSortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class MainViewModelTest {

    private lateinit var repo: NoteRepository
    private lateinit var viewModel: MainViewModel

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        repo = NoteRepository(context, dbName = "test_vm_${System.nanoTime()}.db")
        viewModel = MainViewModel(repo, searchDebounceMs = 0L)
    }

    @After
    fun tearDown() {
        repo.close()
    }

    @Test
    fun refreshSearchTagFilterAndSortOrderWork() = runBlocking(Dispatchers.Main) {
        val id1 = repo.create("Alpha", "First note body", tags = "work", nowMs = 100L)
        val id2 = repo.create("Beta", "Second note with kotlin", tags = "dev,work", nowMs = 200L)

        viewModel.refresh()
        waitUntil { viewModel.uiState.value.notes.size == 2 }

        assertEquals(listOf("dev", "work"), viewModel.uiState.value.availableTags)
        assertEquals(listOf(id2, id1), viewModel.uiState.value.notes.map { it.id })

        // Filter by tag
        viewModel.toggleTag("dev")
        waitUntil { viewModel.uiState.value.notes.size == 1 }
        assertEquals(id2, viewModel.uiState.value.notes[0].id)

        // Clear tag and search FTS
        viewModel.toggleTag("dev")
        waitUntil { viewModel.uiState.value.notes.size == 2 }

        viewModel.onSearchQueryChanged("kot")
        waitUntil { viewModel.uiState.value.notes.size == 1 }
        assertEquals(id2, viewModel.uiState.value.notes[0].id)

        // Clear search and cycle sort order
        viewModel.onSearchQueryChanged("")
        waitUntil { viewModel.uiState.value.notes.size == 2 }

        viewModel.cycleSortOrder() // CREATED_DESC
        assertEquals(NoteSortOrder.CREATED_DESC, viewModel.uiState.value.sortOrder)
        viewModel.cycleSortOrder() // TITLE_ASC
        waitUntil { viewModel.uiState.value.notes.firstOrNull()?.id == id1 }
        assertEquals(listOf(id1, id2), viewModel.uiState.value.notes.map { it.id })
    }

    @Test
    fun multiSelectPinTagsArchiveAndTrashWork() = runBlocking(Dispatchers.Main) {
        val id1 = repo.create("One", "Body 1", tags = "a", nowMs = 100L)
        val id2 = repo.create("Two", "Body 2", tags = "b", nowMs = 200L)

        viewModel.refresh()
        waitUntil { viewModel.uiState.value.notes.size == 2 }

        viewModel.enterSelection(id1)
        viewModel.toggleSelection(id2)
        assertTrue(viewModel.uiState.value.isMultiSelect)
        assertEquals(setOf(id1, id2), viewModel.uiState.value.selectedIds)

        // Pin both
        viewModel.togglePinSelected()
        waitUntil { !viewModel.uiState.value.isMultiSelect && viewModel.uiState.value.notes.all { it.isPinned } }

        // Update tags on id1
        viewModel.enterSelection(id1)
        viewModel.updateTagsSelected("Urgent, Home")
        waitUntil { !viewModel.uiState.value.isMultiSelect && repo.getById(id1)?.tags == "urgent,home" }

        // Archive id1
        viewModel.enterSelection(id1)
        viewModel.archiveSelected()
        waitUntil { !viewModel.uiState.value.isMultiSelect && viewModel.uiState.value.notes.size == 1 }

        viewModel.setFilter(NoteFilter.ARCHIVED)
        waitUntil { viewModel.uiState.value.notes.size == 1 }
        assertEquals(id1, viewModel.uiState.value.notes[0].id)

        // Move id1 to trash then delete forever
        viewModel.enterSelection(id1)
        viewModel.trashOrRestoreSelected()
        waitUntil { viewModel.uiState.value.notes.isEmpty() }

        viewModel.setFilter(NoteFilter.TRASHED)
        waitUntil { viewModel.uiState.value.notes.size == 1 }

        viewModel.enterSelection(id1)
        viewModel.deleteForeverSelected()
        waitUntil { viewModel.uiState.value.notes.isEmpty() }
        assertFalse(viewModel.uiState.value.isMultiSelect)
    }

    private suspend fun waitUntil(predicate: suspend () -> Boolean) {
        repeat(50) {
            if (predicate()) return
            kotlinx.coroutines.delay(20L)
        }
        assertTrue("Condition not met within timeout", predicate())
    }
}
