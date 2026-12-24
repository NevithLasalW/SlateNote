package com.slatenote.app.drawing

import com.slatenote.app.data.NoteRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class NoteRepositoryDrawingTest {

    private lateinit var repo: NoteRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        repo = NoteRepository(context, dbName = "test_drawing_${System.nanoTime()}.db")
    }

    @After
    fun tearDown() {
        repo.close()
    }

    @Test
    fun savesLoadsAndCascadesDrawingDeleteWithParentNote() = runBlocking {
        val noteId = repo.create("Sketch Note", "Body")
        val strokes = listOf(
            DrawStroke(-1, 4f, 255, DrawTool.PEN, listOf(StrokePoint(0.1f, 0.2f), StrokePoint(0.8f, 0.9f)))
        )

        repo.saveDrawing(noteId, BoardBgStyle.SLATE, BoardGridStyle.GRID, strokes, nowMs = 1234L)
        val loaded = repo.getDrawing(noteId)
        assertNotNull(loaded)
        assertEquals(BoardBgStyle.SLATE, loaded!!.bgStyle)
        assertEquals(BoardGridStyle.GRID, loaded.gridStyle)
        assertEquals(1, loaded.strokes.size)

        // Deleting parent note cascades to note_drawings
        repo.permanentDelete(noteId)
        assertNull(repo.getDrawing(noteId))
    }
}
