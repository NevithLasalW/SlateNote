package com.slatenote.app.data

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class NoteRepositoryTest {

    private lateinit var repo: NoteRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        repo = NoteRepository(context, dbName = "test_slatenote_${System.nanoTime()}.db")
    }

    @After
    fun tearDown() {
        repo.close()
    }

    @Test
    fun crudAndSnippetTruncationWorkCorrectly() = runBlocking {
        val longBody = "X".repeat(400) + " tailKeyword"
        val id = repo.create(
            title = "Initial Title",
            body = longBody,
            tags = "Work, Urgent, work",
            isPinned = false,
            nowMs = 1_000L
        )

        val detail = repo.getById(id)
        assertNotNull(detail)
        assertEquals("Initial Title", detail!!.title)
        assertEquals(longBody, detail.body)
        assertEquals("work,urgent", detail.tags)
        assertFalse(detail.isPinned)

        val summaries = repo.getSummaries()
        assertEquals(1, summaries.size)
        assertEquals(NoteRepository.SNIPPET_LENGTH, summaries[0].previewSnippet.length)

        repo.update(id = id, title = "Updated Title", body = "Short body", tags = "personal", nowMs = 2_000L)
        val updated = repo.getById(id)
        assertEquals("Updated Title", updated!!.title)
        assertEquals("Short body", updated.body)
        assertEquals("personal", updated.tags)

        repo.permanentDelete(id)
        assertNull(repo.getById(id))
        assertTrue(repo.getSummaries().isEmpty())
    }

    @Test
    fun fts4PrefixSearchAndTriggersStayInSync() = runBlocking {
        val id = repo.create(
            title = "Architecture Plan",
            body = "SQLite WAL mode with FTS4 triggers and sub-10ms lookup",
            tags = "android,database",
            nowMs = 1_000L
        )

        // Matches title, body, and tags via prefix
        assertEquals(1, repo.searchFts("Archit").size)
        assertEquals(1, repo.searchFts("trig").size)
        assertEquals(1, repo.searchFts("datab").size)

        // Update removes old token and indexes new token via AFTER UPDATE trigger
        repo.update(
            id = id,
            title = "Revised Plan",
            body = "Pure AppCompat with zero animations",
            tags = "ui",
            nowMs = 2_000L
        )
        assertEquals(0, repo.searchFts("trig").size)
        assertEquals(1, repo.searchFts("AppComp").size)
        assertEquals(1, repo.searchFts("ui").size)

        // Delete removes from FTS4 via AFTER DELETE trigger
        repo.permanentDelete(id)
        assertEquals(0, repo.searchFts("AppComp").size)
    }

    @Test
    fun pinningSortingTagFilterAndLifecycleFlagsWork() = runBlocking {
        val oldUnpinned = repo.create("Beta", "body1", tags = "dev", isPinned = false, nowMs = 100L)
        val newerUnpinned = repo.create("Alpha", "body2", tags = "dev,notes", isPinned = false, nowMs = 300L)
        val olderPinned = repo.create("Gamma", "body3", tags = "notes", isPinned = true, nowMs = 200L)

        // Default PINNED_UPDATED_DESC: pinned first, then newest updatedAt
        val defaultList = repo.getSummaries(filter = NoteFilter.ACTIVE, sortOrder = NoteSortOrder.PINNED_UPDATED_DESC)
        assertEquals(listOf(olderPinned, newerUnpinned, oldUnpinned), defaultList.map { it.id })

        // TITLE_ASC
        val alphaList = repo.getSummaries(filter = NoteFilter.ACTIVE, sortOrder = NoteSortOrder.TITLE_ASC)
        assertEquals(listOf(newerUnpinned, oldUnpinned, olderPinned), alphaList.map { it.id })

        // Tag filter
        val devTagged = repo.getSummaries(filter = NoteFilter.ACTIVE, tag = "DEV")
        assertEquals(2, devTagged.size)

        // Toggle pin
        assertFalse(repo.togglePin(olderPinned))
        assertTrue(repo.togglePin(oldUnpinned))

        // Archive and unarchive
        repo.archive(oldUnpinned, nowMs = 400L)
        assertEquals(1, repo.getSummaries(filter = NoteFilter.ARCHIVED).size)
        repo.unarchive(oldUnpinned, nowMs = 450L)
        assertEquals(0, repo.getSummaries(filter = NoteFilter.ARCHIVED).size)

        // Soft delete and restore
        repo.softDelete(newerUnpinned, nowMs = 500L)
        assertEquals(1, repo.getSummaries(filter = NoteFilter.TRASHED).size)
        repo.restore(newerUnpinned, nowMs = 550L)
        assertEquals(0, repo.getSummaries(filter = NoteFilter.TRASHED).size)
    }

    @Test
    fun purgeOldTrashDeletesOnlyExpiredTrashedNotes() = runBlocking {
        val now = TimeUnit.DAYS.toMillis(100)
        val thirtyOneDaysAgo = now - TimeUnit.DAYS.toMillis(31)
        val fiveDaysAgo = now - TimeUnit.DAYS.toMillis(5)

        val expiredTrashId = repo.create("Old Trash", "gone", nowMs = thirtyOneDaysAgo)
        repo.softDelete(expiredTrashId, nowMs = thirtyOneDaysAgo)

        val recentTrashId = repo.create("Recent Trash", "keep", nowMs = fiveDaysAgo)
        repo.softDelete(recentTrashId, nowMs = fiveDaysAgo)

        val activeOldId = repo.create("Old Active", "keep active", nowMs = thirtyOneDaysAgo)

        val purgedCount = repo.purgeOldTrash(maxAgeDays = 30, nowMs = now)
        assertEquals(1, purgedCount)
        assertNull(repo.getById(expiredTrashId))
        assertNotNull(repo.getById(recentTrashId))
        assertNotNull(repo.getById(activeOldId))
    }
}
