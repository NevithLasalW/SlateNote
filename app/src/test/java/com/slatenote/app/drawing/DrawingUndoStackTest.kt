package com.slatenote.app.drawing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawingUndoStackTest {

    @Test
    fun capsHistoryAtMaxStepsAndSupportsUndoRedo() {
        val stack = DrawingUndoStack(maxSteps = 40)
        stack.reset(emptyList())
        assertFalse(stack.canUndo)

        val dummyStroke = DrawStroke(-1, 3f, 255, DrawTool.PEN, listOf(StrokePoint(0.1f, 0.1f)))
        for (i in 1..45) {
            stack.push(List(i) { dummyStroke })
        }

        // With maxSteps = 40, we can undo 39 times (down to list of size 7)
        var undoCount = 0
        while (stack.canUndo) {
            val res = stack.undo()
            assertTrue(res != null)
            undoCount++
        }
        assertEquals(39, undoCount)
        assertNull(stack.undo())

        assertTrue(stack.canRedo)
        val redone = stack.redo()
        assertEquals(8, redone?.size)
    }
}
