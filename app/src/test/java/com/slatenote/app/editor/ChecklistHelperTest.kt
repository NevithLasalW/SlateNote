package com.slatenote.app.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChecklistHelperTest {

    @Test
    fun toggleChecklistLineAddsAndRemovesPrefix() {
        val added = ChecklistHelper.toggleChecklistLine("Buy milk", cursorPos = 3)
        assertEquals("[ ] Buy milk", added.text)
        assertEquals(7, added.cursorPos)

        val removed = ChecklistHelper.toggleChecklistLine(added.text, added.cursorPos)
        assertEquals("Buy milk", removed.text)
        assertEquals(3, removed.cursorPos)
    }

    @Test
    fun toggleCheckStateFlipsUncheckedAndChecked() {
        val checked = ChecklistHelper.toggleCheckState("[ ] Task 1\n[x] Task 2", cursorPos = 5)
        assertEquals("[x] Task 1\n[x] Task 2", checked.text)

        val unchecked = ChecklistHelper.toggleCheckState(checked.text, cursorPos = 15)
        assertEquals("[x] Task 1\n[ ] Task 2", unchecked.text)
    }

    @Test
    fun handleNewlineInsertedContinuesOrExitsChecklist() {
        // Non-empty checkbox line + Enter -> inserts "[ ] " on new line
        val withNewline = "[ ] First item\n"
        val continued = ChecklistHelper.handleNewlineInserted(withNewline, newlineIndex = withNewline.length - 1)
        assertEquals("[ ] First item\n[ ] ", continued?.text)
        assertEquals(continued!!.text.length, continued.cursorPos)

        // Empty checkbox line + Enter -> removes empty "[ ] " and newline
        val emptyCheckboxEnter = "[ ] First item\n[ ] \n"
        val exited = ChecklistHelper.handleNewlineInserted(
            emptyCheckboxEnter,
            newlineIndex = emptyCheckboxEnter.length - 1
        )
        assertEquals("[ ] First item\n", exited?.text)

        // Normal line + Enter -> returns null
        assertNull(ChecklistHelper.handleNewlineInserted("Plain text\n", newlineIndex = 10))
    }
}
