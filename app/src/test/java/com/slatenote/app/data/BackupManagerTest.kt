package com.slatenote.app.data

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class BackupManagerTest {

    private lateinit var repo: NoteRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        repo = NoteRepository(context, dbName = "test_backup_${System.nanoTime()}.db")
    }

    @After
    fun tearDown() {
        repo.close()
    }

    @Test
    fun jsonRoundTripAndMergeDeduplicationWork() = runBlocking {
        repo.create("Existing Note", "Body 1", tags = "work", isPinned = true, nowMs = 1_000L)
        val exported = repo.exportAllDetails()
        val json = BackupManager.toJson(exported, exportedAtMs = 5_000L)

        val parsed = BackupManager.fromJson(json)
        assertEquals(1, parsed.size)
        assertEquals("Existing Note", parsed[0].title)
        assertEquals("work", parsed[0].tags)

        // Importing the same note + a new note should skip the duplicate and insert only 1
        val newNote = NoteDetail(
            id = 0L,
            title = "Imported Note",
            body = "Body 2",
            tags = "personal",
            isPinned = false,
            isArchived = false,
            isTrashed = false,
            createdAt = 2_000L,
            updatedAt = 2_000L
        )
        val insertedCount = repo.importNotes(parsed + newNote)
        assertEquals(1, insertedCount)
        assertEquals(2, repo.exportAllDetails().size)
    }
}
