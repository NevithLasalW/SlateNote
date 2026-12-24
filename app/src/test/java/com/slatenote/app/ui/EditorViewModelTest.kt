package com.slatenote.app.ui

import com.slatenote.app.data.NoteRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class EditorViewModelTest {

    private lateinit var repo: NoteRepository
    private lateinit var viewModel: EditorViewModel

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        repo = NoteRepository(context, dbName = "test_editor_${System.nanoTime()}.db")
        viewModel = EditorViewModel(repo, autoSaveDebounceMs = 0L)
    }

    @After
    fun tearDown() {
        repo.close()
    }

    @Test
    fun autoSaveCreatesUpdatesAndComputesStats() = runBlocking(Dispatchers.Main) {
        viewModel.load(-1L)
        viewModel.onContentChanged("Title 1", "Hello world", "work", bodyCursor = 11)

        waitUntil { viewModel.uiState.value.noteId > 0L && viewModel.uiState.value.saveStatus == SaveStatus.SAVED }
        val savedId = viewModel.uiState.value.noteId
        assertEquals(2, viewModel.uiState.value.wordCount)
        assertEquals(11, viewModel.uiState.value.charCount)

        val stored = repo.getById(savedId)
        assertNotNull(stored)
        assertEquals("Title 1", stored!!.title)
        assertEquals("Hello world", stored.body)
        assertEquals("work", stored.tags)
    }

    @Test
    fun blankNoteIsDiscardedOnExitFlush() = runBlocking(Dispatchers.Main) {
        viewModel.load(-1L)
        viewModel.onContentChanged("Temp", "Body", "", bodyCursor = 4)
        waitUntil { viewModel.uiState.value.noteId > 0L }

        viewModel.onContentChanged("", "", "", bodyCursor = 0)
        viewModel.flushSaveAsync(discardIfBlank = true)

        waitUntil { repo.getSummaries().isEmpty() }
        assertTrue(repo.getSummaries().isEmpty())
    }

    private suspend fun waitUntil(predicate: suspend () -> Boolean) {
        repeat(50) {
            if (predicate()) return
            delay(20L)
        }
        assertTrue("Condition not met within timeout", predicate())
    }
}
