package com.slatenote.app.editor

/**
 * Lightweight plain-text Markdown checklist utilities (`[ ] ` and `[x] `).
 */
data class TextEditResult(
    val text: String,
    val cursorPos: Int
)

object ChecklistHelper {

    const val UNCHECKED_PREFIX = "[ ] "
    const val CHECKED_PREFIX = "[x] "
    private const val PREFIX_LEN = 4

    /**
     * Toggles `[ ] ` on the line containing [cursorPos].
     * If the line already starts with `[ ] ` or `[x] `, removes the prefix.
     */
    fun toggleChecklistLine(text: String, cursorPos: Int): TextEditResult {
        val safeCursor = cursorPos.coerceIn(0, text.length)
        val lineStart = findLineStart(text, safeCursor)
        val lineEnd = findLineEnd(text, safeCursor)
        val line = text.substring(lineStart, lineEnd)

        return if (hasCheckboxPrefix(line)) {
            val updated = text.removeRange(lineStart, lineStart + PREFIX_LEN)
            val newCursor = if (safeCursor >= lineStart + PREFIX_LEN) {
                safeCursor - PREFIX_LEN
            } else {
                lineStart
            }
            TextEditResult(updated, newCursor.coerceIn(0, updated.length))
        } else {
            val updated = text.substring(0, lineStart) + UNCHECKED_PREFIX + text.substring(lineStart)
            val newCursor = safeCursor + PREFIX_LEN
            TextEditResult(updated, newCursor.coerceIn(0, updated.length))
        }
    }

    /**
     * Flips `[ ] ` <-> `[x] ` on the line containing [cursorPos].
     * If the line is not a checklist line, prepends `[ ] `.
     */
    fun toggleCheckState(text: String, cursorPos: Int): TextEditResult {
        val safeCursor = cursorPos.coerceIn(0, text.length)
        val lineStart = findLineStart(text, safeCursor)
        val lineEnd = findLineEnd(text, safeCursor)
        val line = text.substring(lineStart, lineEnd)

        return when {
            line.startsWith(UNCHECKED_PREFIX) -> {
                val updated = text.replaceRange(lineStart, lineStart + PREFIX_LEN, CHECKED_PREFIX)
                TextEditResult(updated, safeCursor)
            }
            line.startsWith(CHECKED_PREFIX, ignoreCase = true) -> {
                val updated = text.replaceRange(lineStart, lineStart + PREFIX_LEN, UNCHECKED_PREFIX)
                TextEditResult(updated, safeCursor)
            }
            else -> toggleChecklistLine(text, safeCursor)
        }
    }

    /**
     * Handles pressing Enter at [newlineIndex] (just after `\n` was inserted).
     * - If the previous line was a non-empty checkbox line, inserts `[ ] ` on the new line.
     * - If the previous line was an empty checkbox (`[ ] ` or `[x] `), removes it instead.
     * Returns null if the previous line was not a checkbox line.
     */
    fun handleNewlineInserted(text: String, newlineIndex: Int): TextEditResult? {
        if (newlineIndex < 0 || newlineIndex >= text.length || text[newlineIndex] != '\n') {
            return null
        }

        val prevLineStart = findLineStart(text, newlineIndex)
        val prevLine = text.substring(prevLineStart, newlineIndex)
        if (!hasCheckboxPrefix(prevLine)) {
            return null
        }

        val prevContent = prevLine.substring(PREFIX_LEN)
        return if (prevContent.isBlank()) {
            // Remove empty checkbox prefix + the newly inserted newline
            val updated = text.removeRange(prevLineStart, newlineIndex + 1)
            TextEditResult(updated, prevLineStart.coerceIn(0, updated.length))
        } else {
            val insertAt = newlineIndex + 1
            val updated = text.substring(0, insertAt) + UNCHECKED_PREFIX + text.substring(insertAt)
            TextEditResult(updated, insertAt + PREFIX_LEN)
        }
    }

    private fun hasCheckboxPrefix(line: String): Boolean {
        return line.startsWith(UNCHECKED_PREFIX) || line.startsWith(CHECKED_PREFIX, ignoreCase = true)
    }

    private fun findLineStart(text: String, pos: Int): Int {
        if (pos <= 0) return 0
        val idx = text.lastIndexOf('\n', startIndex = pos - 1)
        return if (idx == -1) 0 else idx + 1
    }

    private fun findLineEnd(text: String, pos: Int): Int {
        val idx = text.indexOf('\n', startIndex = pos)
        return if (idx == -1) text.length else idx
    }
}
