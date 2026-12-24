package com.slatenote.app.drawing

/**
 * Vector-based Undo/Redo stack capped at 40 steps.
 */
class DrawingUndoStack(private val maxSteps: Int = MAX_STEPS) {

    private val undoStack = ArrayDeque<List<DrawStroke>>()
    private val redoStack = ArrayDeque<List<DrawStroke>>()

    val canUndo: Boolean get() = undoStack.size > 1
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun reset(initialStrokes: List<DrawStroke>) {
        undoStack.clear()
        redoStack.clear()
        undoStack.addLast(initialStrokes.toList())
    }

    fun push(strokes: List<DrawStroke>) {
        undoStack.addLast(strokes.toList())
        while (undoStack.size > maxSteps) {
            undoStack.removeFirst()
        }
        redoStack.clear()
    }

    fun undo(): List<DrawStroke>? {
        if (!canUndo) return null
        val popped = undoStack.removeLast()
        redoStack.addLast(popped)
        while (redoStack.size > maxSteps) {
            redoStack.removeFirst()
        }
        return undoStack.lastOrNull()
    }

    fun redo(): List<DrawStroke>? {
        if (!canRedo) return null
        val restored = redoStack.removeLast()
        undoStack.addLast(restored)
        while (undoStack.size > maxSteps) {
            undoStack.removeFirst()
        }
        return restored
    }

    companion object {
        const val MAX_STEPS = 40
    }
}
