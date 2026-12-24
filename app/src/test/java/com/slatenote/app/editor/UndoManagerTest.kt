package com.slatenote.app.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UndoManagerTest {

    @Test
    fun groupsConsecutiveWordCharsAndBreaksOnSpace() {
        val manager = UndoManager(maxStates = 30)
        manager.reset(EditorSnapshot("T", "", "", 0))

        // Typing "hi" character by character should group into one word undo step
        manager.recordEdit(EditorSnapshot("T", "h", "", 1))
        manager.recordEdit(EditorSnapshot("T", "hi", "", 2))
        assertTrue(manager.canUndo)

        // Space forces a boundary, then typing "ok" groups into next word step
        manager.recordEdit(EditorSnapshot("T", "hi ", "", 3))
        manager.recordEdit(EditorSnapshot("T", "hi o", "", 4))
        manager.recordEdit(EditorSnapshot("T", "hi ok", "", 5))

        val undo1 = manager.undo()
        assertEquals("hi ", undo1?.body)

        val undo2 = manager.undo()
        assertEquals("hi", undo2?.body)

        val undo3 = manager.undo()
        assertEquals("", undo3?.body)
        assertFalse(manager.canUndo)

        val redo1 = manager.redo()
        assertEquals("hi", redo1?.body)
    }

    @Test
    fun capsHistoryAtMaxStates() {
        val manager = UndoManager(maxStates = 3)
        manager.reset(EditorSnapshot("", "0", "", 1))
        manager.recordEdit(EditorSnapshot("", "1", "", 1), forceBoundary = true)
        manager.recordEdit(EditorSnapshot("", "2", "", 1), forceBoundary = true)
        manager.recordEdit(EditorSnapshot("", "3", "", 1), forceBoundary = true)

        assertEquals("2", manager.undo()?.body)
        assertEquals("1", manager.undo()?.body)
        assertNull(manager.undo())
    }
}
