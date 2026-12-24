package com.slatenote.app.editor

/**
 * Memory-safe, word/character-grouped undo/redo manager capped at [maxStates] snapshots.
 */
data class EditorSnapshot(
    val title: String,
    val body: String,
    val tags: String,
    val bodyCursor: Int = 0
)

class UndoManager(private val maxStates: Int = MAX_STATES) {

    private val undoStack = ArrayDeque<EditorSnapshot>()
    private val redoStack = ArrayDeque<EditorSnapshot>()
    private var lastEditWasWordChar = false

    val canUndo: Boolean get() = undoStack.size > 1
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun reset(initial: EditorSnapshot) {
        undoStack.clear()
        redoStack.clear()
        undoStack.addLast(initial)
        lastEditWasWordChar = false
    }

    /**
     * Records a new snapshot, coalescing consecutive single-character word edits
     * into the current top state to preserve memory and provide natural word-level undo.
     */
    fun recordEdit(next: EditorSnapshot, forceBoundary: Boolean = false) {
        val current = undoStack.lastOrNull()
        if (current == null) {
            undoStack.addLast(next)
            return
        }
        if (current.title == next.title && current.body == next.body && current.tags == next.tags) {
            return
        }

        val isSingleWordCharAppend = !forceBoundary &&
            current.title == next.title &&
            current.tags == next.tags &&
            next.body.length == current.body.length + 1 &&
            next.bodyCursor in 1..next.body.length &&
            isWordChar(next.body[next.bodyCursor - 1])

        if (isSingleWordCharAppend && lastEditWasWordChar && undoStack.size > 1) {
            undoStack.removeLast()
            undoStack.addLast(next)
        } else {
            undoStack.addLast(next)
            trimToMax()
        }

        lastEditWasWordChar = isSingleWordCharAppend
        redoStack.clear()
    }

    fun undo(): EditorSnapshot? {
        if (!canUndo) return null
        val popped = undoStack.removeLast()
        redoStack.addLast(popped)
        if (redoStack.size > maxStates) {
            redoStack.removeFirst()
        }
        lastEditWasWordChar = false
        return undoStack.lastOrNull()
    }

    fun redo(): EditorSnapshot? {
        if (!canRedo) return null
        val restored = redoStack.removeLast()
        undoStack.addLast(restored)
        trimToMax()
        lastEditWasWordChar = false
        return restored
    }

    private fun trimToMax() {
        while (undoStack.size > maxStates) {
            undoStack.removeFirst()
        }
    }

    private fun isWordChar(ch: Char): Boolean = ch.isLetterOrDigit() || ch == '_'

    companion object {
        const val MAX_STATES = 30
    }
}
