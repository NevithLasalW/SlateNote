package com.slatenote.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.slatenote.app.drawing.BoardBgStyle
import com.slatenote.app.drawing.BoardGridStyle
import com.slatenote.app.drawing.DrawStroke
import com.slatenote.app.drawing.DrawingSerializer
import com.slatenote.app.drawing.NoteDrawing
import com.slatenote.app.drawing.SketchFileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Coroutine-based repository for SlateNote persistence.
 * Every SQLite read and write executes strictly on Dispatchers.IO.
 */
class NoteRepository(
    context: Context,
    dbName: String = SlateNoteDbHelper.DATABASE_NAME
) {

    private val dbHelper = SlateNoteDbHelper(context.applicationContext, dbName)
    private val sketchStore = SketchFileStore(context.applicationContext)
    private val imageStore = NoteImageStore(context.applicationContext)

    suspend fun create(
        title: String,
        body: String,
        tags: String = "",
        isPinned: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): Long = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put(SlateNoteDbHelper.COL_TITLE, title)
            put(SlateNoteDbHelper.COL_BODY, body)
            put(SlateNoteDbHelper.COL_TAGS, TagNormalizer.normalize(tags))
            put(SlateNoteDbHelper.COL_IS_PINNED, if (isPinned) 1 else 0)
            put(SlateNoteDbHelper.COL_IS_ARCHIVED, 0)
            put(SlateNoteDbHelper.COL_IS_TRASHED, 0)
            put(SlateNoteDbHelper.COL_CREATED_AT, nowMs)
            put(SlateNoteDbHelper.COL_UPDATED_AT, nowMs)
        }
        db.insertOrThrow(SlateNoteDbHelper.TABLE_NOTES, null, values)
    }

    suspend fun update(
        id: Long,
        title: String,
        body: String,
        tags: String = "",
        isPinned: Boolean? = null,
        nowMs: Long = System.currentTimeMillis()
    ): Int = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put(SlateNoteDbHelper.COL_TITLE, title)
            put(SlateNoteDbHelper.COL_BODY, body)
            put(SlateNoteDbHelper.COL_TAGS, TagNormalizer.normalize(tags))
            put(SlateNoteDbHelper.COL_UPDATED_AT, nowMs)
            if (isPinned != null) {
                put(SlateNoteDbHelper.COL_IS_PINNED, if (isPinned) 1 else 0)
            }
        }
        db.update(
            SlateNoteDbHelper.TABLE_NOTES,
            values,
            "${SlateNoteDbHelper.COL_ID} = ?",
            arrayOf(id.toString())
        )
    }

    suspend fun getById(id: Long): NoteDetail? = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        val sql = """
            SELECT
                ${SlateNoteDbHelper.COL_ID},
                ${SlateNoteDbHelper.COL_TITLE},
                ${SlateNoteDbHelper.COL_BODY},
                ${SlateNoteDbHelper.COL_TAGS},
                ${SlateNoteDbHelper.COL_IS_PINNED},
                ${SlateNoteDbHelper.COL_IS_ARCHIVED},
                ${SlateNoteDbHelper.COL_IS_TRASHED},
                ${SlateNoteDbHelper.COL_CREATED_AT},
                ${SlateNoteDbHelper.COL_UPDATED_AT}
            FROM ${SlateNoteDbHelper.TABLE_NOTES}
            WHERE ${SlateNoteDbHelper.COL_ID} = ?
            LIMIT 1
        """.trimIndent()

        db.rawQuery(sql, arrayOf(id.toString())).use { cursor ->
            if (!cursor.moveToFirst()) return@withContext null
            NoteDetail(
                id = cursor.getLong(0),
                title = cursor.getString(1),
                body = cursor.getString(2),
                tags = cursor.getString(3),
                isPinned = cursor.getInt(4) == 1,
                isArchived = cursor.getInt(5) == 1,
                isTrashed = cursor.getInt(6) == 1,
                createdAt = cursor.getLong(7),
                updatedAt = cursor.getLong(8)
            )
        }
    }

    suspend fun getSummaries(
        filter: NoteFilter = NoteFilter.ACTIVE,
        tag: String? = null,
        sortOrder: NoteSortOrder = NoteSortOrder.PINNED_UPDATED_DESC
    ): List<NoteSummary> = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        val whereClauses = mutableListOf<String>()
        val args = mutableListOf<String>()

        appendFilterClause(filter, alias = "", whereClauses = whereClauses)

        val normalizedTag = tag?.let { TagNormalizer.normalize(it) }.orEmpty()
        if (normalizedTag.isNotEmpty()) {
            whereClauses.add("(',' || ${SlateNoteDbHelper.COL_TAGS} || ',') LIKE ?")
            args.add("%,$normalizedTag,%")
        }

        val orderBy = buildOrderBy(sortOrder, alias = "")

        val sql = """
            SELECT
                ${SlateNoteDbHelper.COL_ID},
                ${SlateNoteDbHelper.COL_TITLE},
                SUBSTR(${SlateNoteDbHelper.COL_BODY}, 1, $SNIPPET_LENGTH) AS preview_snippet,
                ${SlateNoteDbHelper.COL_TAGS},
                ${SlateNoteDbHelper.COL_IS_PINNED},
                ${SlateNoteDbHelper.COL_IS_ARCHIVED},
                ${SlateNoteDbHelper.COL_IS_TRASHED},
                ${SlateNoteDbHelper.COL_UPDATED_AT}
            FROM ${SlateNoteDbHelper.TABLE_NOTES}
            WHERE ${whereClauses.joinToString(" AND ")}
            ORDER BY $orderBy
        """.trimIndent()

        db.rawQuery(sql, args.toTypedArray()).use { cursor ->
            readSummaries(cursor)
        }
    }

    suspend fun searchFts(
        query: String,
        filter: NoteFilter = NoteFilter.ACTIVE,
        tag: String? = null,
        sortOrder: NoteSortOrder = NoteSortOrder.PINNED_UPDATED_DESC
    ): List<NoteSummary> = withContext(Dispatchers.IO) {
        val ftsQuery = FtsQuerySanitizer.buildPrefixQuery(query)
        if (ftsQuery.isEmpty()) {
            return@withContext getSummaries(filter = filter, tag = tag, sortOrder = sortOrder)
        }

        val db = dbHelper.readableDatabase
        val whereClauses = mutableListOf("${SlateNoteDbHelper.TABLE_NOTES_FTS} MATCH ?")
        val args = mutableListOf(ftsQuery)

        appendFilterClause(filter, alias = "n.", whereClauses = whereClauses)

        val normalizedTag = tag?.let { TagNormalizer.normalize(it) }.orEmpty()
        if (normalizedTag.isNotEmpty()) {
            whereClauses.add("(',' || n.${SlateNoteDbHelper.COL_TAGS} || ',') LIKE ?")
            args.add("%,$normalizedTag,%")
        }

        val orderBy = buildOrderBy(sortOrder, alias = "n.")

        val sql = """
            SELECT
                n.${SlateNoteDbHelper.COL_ID},
                n.${SlateNoteDbHelper.COL_TITLE},
                SUBSTR(n.${SlateNoteDbHelper.COL_BODY}, 1, $SNIPPET_LENGTH) AS preview_snippet,
                n.${SlateNoteDbHelper.COL_TAGS},
                n.${SlateNoteDbHelper.COL_IS_PINNED},
                n.${SlateNoteDbHelper.COL_IS_ARCHIVED},
                n.${SlateNoteDbHelper.COL_IS_TRASHED},
                n.${SlateNoteDbHelper.COL_UPDATED_AT}
            FROM ${SlateNoteDbHelper.TABLE_NOTES_FTS} f
            INNER JOIN ${SlateNoteDbHelper.TABLE_NOTES} n ON n.${SlateNoteDbHelper.COL_ID} = f.docid
            WHERE ${whereClauses.joinToString(" AND ")}
            ORDER BY $orderBy
        """.trimIndent()

        db.rawQuery(sql, args.toTypedArray()).use { cursor ->
            readSummaries(cursor)
        }
    }

    suspend fun getAllDistinctTags(filter: NoteFilter = NoteFilter.ACTIVE): List<String> =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase
            val whereClauses = mutableListOf("${SlateNoteDbHelper.COL_TAGS} != ''")
            appendFilterClause(filter, alias = "", whereClauses = whereClauses)

            val sql = """
                SELECT ${SlateNoteDbHelper.COL_TAGS}
                FROM ${SlateNoteDbHelper.TABLE_NOTES}
                WHERE ${whereClauses.joinToString(" AND ")}
            """.trimIndent()

            val tagSet = sortedSetOf<String>()
            db.rawQuery(sql, null).use { cursor ->
                while (cursor.moveToNext()) {
                    val raw = cursor.getString(0)
                    if (raw.isNotEmpty()) {
                        raw.split(',').forEach { token ->
                            val clean = token.trim()
                            if (clean.isNotEmpty()) tagSet.add(clean)
                        }
                    }
                }
            }
            tagSet.toList()
        }

    suspend fun togglePin(id: Long): Boolean = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.execSQL(
            """
            UPDATE ${SlateNoteDbHelper.TABLE_NOTES}
            SET ${SlateNoteDbHelper.COL_IS_PINNED} = CASE WHEN ${SlateNoteDbHelper.COL_IS_PINNED} = 1 THEN 0 ELSE 1 END
            WHERE ${SlateNoteDbHelper.COL_ID} = ?
            """.trimIndent(),
            arrayOf(id)
        )
        db.rawQuery(
            "SELECT ${SlateNoteDbHelper.COL_IS_PINNED} FROM ${SlateNoteDbHelper.TABLE_NOTES} WHERE ${SlateNoteDbHelper.COL_ID} = ?",
            arrayOf(id.toString())
        ).use { cursor ->
            cursor.moveToFirst() && cursor.getInt(0) == 1
        }
    }

    suspend fun setPinnedBatch(ids: Collection<Long>, pinned: Boolean): Unit = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        val db = dbHelper.writableDatabase
        runInTransaction(db) {
            val values = ContentValues().apply {
                put(SlateNoteDbHelper.COL_IS_PINNED, if (pinned) 1 else 0)
            }
            ids.forEach { id ->
                db.update(
                    SlateNoteDbHelper.TABLE_NOTES,
                    values,
                    "${SlateNoteDbHelper.COL_ID} = ?",
                    arrayOf(id.toString())
                )
            }
        }
    }

    suspend fun updateTagsBatch(
        ids: Collection<Long>,
        tags: String,
        nowMs: Long = System.currentTimeMillis()
    ): Unit = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        val normalized = TagNormalizer.normalize(tags)
        val db = dbHelper.writableDatabase
        runInTransaction(db) {
            val values = ContentValues().apply {
                put(SlateNoteDbHelper.COL_TAGS, normalized)
                put(SlateNoteDbHelper.COL_UPDATED_AT, nowMs)
            }
            ids.forEach { id ->
                db.update(
                    SlateNoteDbHelper.TABLE_NOTES,
                    values,
                    "${SlateNoteDbHelper.COL_ID} = ?",
                    arrayOf(id.toString())
                )
            }
        }
    }

    suspend fun archive(id: Long, nowMs: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        updateFlags(id = id, isArchived = 1, isTrashed = 0, isPinned = 0, nowMs = nowMs)
    }

    suspend fun archiveBatch(ids: Collection<Long>, nowMs: Long = System.currentTimeMillis()): Unit =
        updateFlagsBatch(ids = ids, isArchived = 1, isTrashed = 0, isPinned = 0, nowMs = nowMs)

    suspend fun unarchive(id: Long, nowMs: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        updateFlags(id = id, isArchived = 0, isTrashed = 0, isPinned = null, nowMs = nowMs)
    }

    suspend fun unarchiveBatch(ids: Collection<Long>, nowMs: Long = System.currentTimeMillis()): Unit =
        updateFlagsBatch(ids = ids, isArchived = 0, isTrashed = 0, isPinned = null, nowMs = nowMs)

    suspend fun softDelete(id: Long, nowMs: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        updateFlags(id = id, isArchived = null, isTrashed = 1, isPinned = 0, nowMs = nowMs)
    }

    suspend fun softDeleteBatch(ids: Collection<Long>, nowMs: Long = System.currentTimeMillis()): Unit =
        updateFlagsBatch(ids = ids, isArchived = null, isTrashed = 1, isPinned = 0, nowMs = nowMs)

    suspend fun restore(id: Long, nowMs: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        updateFlags(id = id, isArchived = 0, isTrashed = 0, isPinned = null, nowMs = nowMs)
    }

    suspend fun restoreBatch(ids: Collection<Long>, nowMs: Long = System.currentTimeMillis()): Unit =
        updateFlagsBatch(ids = ids, isArchived = 0, isTrashed = 0, isPinned = null, nowMs = nowMs)

    suspend fun permanentDelete(id: Long): Int = withContext(Dispatchers.IO) {
        val imagePaths = getImagePathsForNotes(listOf(id))
        val db = dbHelper.writableDatabase
        val rows = db.delete(
            SlateNoteDbHelper.TABLE_NOTES,
            "${SlateNoteDbHelper.COL_ID} = ?",
            arrayOf(id.toString())
        )
        sketchStore.deletePreview(id)
        imagePaths.forEach { imageStore.deleteFile(it) }
        rows
    }

    suspend fun permanentDeleteBatch(ids: Collection<Long>): Unit = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        val imagePaths = getImagePathsForNotes(ids)
        val db = dbHelper.writableDatabase
        runInTransaction(db) {
            ids.forEach { id ->
                db.delete(
                    SlateNoteDbHelper.TABLE_NOTES,
                    "${SlateNoteDbHelper.COL_ID} = ?",
                    arrayOf(id.toString())
                )
            }
        }
        ids.forEach { sketchStore.deletePreview(it) }
        imagePaths.forEach { imageStore.deleteFile(it) }
    }

    suspend fun purgeOldTrash(
        maxAgeDays: Long = DEFAULT_TRASH_RETENTION_DAYS,
        nowMs: Long = System.currentTimeMillis()
    ): Int = withContext(Dispatchers.IO) {
        val cutoffMs = nowMs - TimeUnit.DAYS.toMillis(maxAgeDays)
        val db = dbHelper.writableDatabase
        val expiredIds = mutableListOf<Long>()
        db.rawQuery(
            "SELECT ${SlateNoteDbHelper.COL_ID} FROM ${SlateNoteDbHelper.TABLE_NOTES} WHERE ${SlateNoteDbHelper.COL_IS_TRASHED} = 1 AND ${SlateNoteDbHelper.COL_UPDATED_AT} < ?",
            arrayOf(cutoffMs.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                expiredIds.add(cursor.getLong(0))
            }
        }
        val imagePaths = getImagePathsForNotes(expiredIds)
        val deleted = db.delete(
            SlateNoteDbHelper.TABLE_NOTES,
            "${SlateNoteDbHelper.COL_IS_TRASHED} = 1 AND ${SlateNoteDbHelper.COL_UPDATED_AT} < ?",
            arrayOf(cutoffMs.toString())
        )
        expiredIds.forEach { sketchStore.deletePreview(it) }
        imagePaths.forEach { imageStore.deleteFile(it) }
        deleted
    }

    suspend fun getNoteImages(noteId: Long): List<NoteImage> = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        val sql = """
            SELECT
                ${SlateNoteDbHelper.COL_IMG_ID},
                ${SlateNoteDbHelper.COL_IMG_NOTE_ID},
                ${SlateNoteDbHelper.COL_IMG_FILE_PATH},
                ${SlateNoteDbHelper.COL_CREATED_AT}
            FROM ${SlateNoteDbHelper.TABLE_NOTE_IMAGES}
            WHERE ${SlateNoteDbHelper.COL_IMG_NOTE_ID} = ?
            ORDER BY ${SlateNoteDbHelper.COL_CREATED_AT} ASC
        """.trimIndent()
        db.rawQuery(sql, arrayOf(noteId.toString())).use { cursor ->
            val list = ArrayList<NoteImage>(cursor.count.coerceAtLeast(0))
            while (cursor.moveToNext()) {
                list.add(
                    NoteImage(
                        id = cursor.getLong(0),
                        noteId = cursor.getLong(1),
                        filePath = cursor.getString(2),
                        createdAt = cursor.getLong(3)
                    )
                )
            }
            list
        }
    }

    suspend fun addNoteImage(
        noteId: Long,
        filePath: String,
        nowMs: Long = System.currentTimeMillis()
    ): Long = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put(SlateNoteDbHelper.COL_IMG_NOTE_ID, noteId)
            put(SlateNoteDbHelper.COL_IMG_FILE_PATH, filePath)
            put(SlateNoteDbHelper.COL_CREATED_AT, nowMs)
        }
        db.insertOrThrow(SlateNoteDbHelper.TABLE_NOTE_IMAGES, null, values)
    }

    suspend fun deleteNoteImage(imageId: Long, filePath: String): Unit = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.delete(
            SlateNoteDbHelper.TABLE_NOTE_IMAGES,
            "${SlateNoteDbHelper.COL_IMG_ID} = ?",
            arrayOf(imageId.toString())
        )
        imageStore.deleteFile(filePath)
    }

    private fun getImagePathsForNotes(ids: Collection<Long>): List<String> {
        if (ids.isEmpty()) return emptyList()
        val db = dbHelper.readableDatabase
        val paths = mutableListOf<String>()
        ids.forEach { id ->
            db.rawQuery(
                "SELECT ${SlateNoteDbHelper.COL_IMG_FILE_PATH} FROM ${SlateNoteDbHelper.TABLE_NOTE_IMAGES} WHERE ${SlateNoteDbHelper.COL_IMG_NOTE_ID} = ?",
                arrayOf(id.toString())
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    paths.add(cursor.getString(0))
                }
            }
        }
        return paths
    }

    suspend fun getDrawing(noteId: Long): NoteDrawing? = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        val sql = """
            SELECT
                ${SlateNoteDbHelper.COL_BG_STYLE},
                ${SlateNoteDbHelper.COL_GRID_STYLE},
                ${SlateNoteDbHelper.COL_STROKES_JSON},
                ${SlateNoteDbHelper.COL_UPDATED_AT}
            FROM ${SlateNoteDbHelper.TABLE_NOTE_DRAWINGS}
            WHERE ${SlateNoteDbHelper.COL_DRAWING_NOTE_ID} = ?
            LIMIT 1
        """.trimIndent()
        db.rawQuery(sql, arrayOf(noteId.toString())).use { cursor ->
            if (!cursor.moveToFirst()) return@withContext null
            val bg = try {
                BoardBgStyle.valueOf(cursor.getString(0))
            } catch (_: IllegalArgumentException) {
                BoardBgStyle.BLACKBOARD
            }
            val grid = try {
                BoardGridStyle.valueOf(cursor.getString(1))
            } catch (_: IllegalArgumentException) {
                BoardGridStyle.NONE
            }
            val strokes = DrawingSerializer.fromJson(cursor.getString(2))
            NoteDrawing(
                noteId = noteId,
                bgStyle = bg,
                gridStyle = grid,
                strokes = strokes,
                updatedAt = cursor.getLong(3)
            )
        }
    }

    suspend fun saveDrawing(
        noteId: Long,
        bgStyle: BoardBgStyle,
        gridStyle: BoardGridStyle,
        strokes: List<DrawStroke>,
        nowMs: Long = System.currentTimeMillis()
    ): Unit = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put(SlateNoteDbHelper.COL_DRAWING_NOTE_ID, noteId)
            put(SlateNoteDbHelper.COL_BG_STYLE, bgStyle.name)
            put(SlateNoteDbHelper.COL_GRID_STYLE, gridStyle.name)
            put(SlateNoteDbHelper.COL_STROKES_JSON, DrawingSerializer.toJson(strokes))
            put(SlateNoteDbHelper.COL_UPDATED_AT, nowMs)
        }
        db.insertWithOnConflict(
            SlateNoteDbHelper.TABLE_NOTE_DRAWINGS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    suspend fun deleteDrawing(noteId: Long): Unit = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.delete(
            SlateNoteDbHelper.TABLE_NOTE_DRAWINGS,
            "${SlateNoteDbHelper.COL_DRAWING_NOTE_ID} = ?",
            arrayOf(noteId.toString())
        )
        sketchStore.deletePreview(noteId)
    }

    suspend fun exportAllDetails(): List<NoteDetail> = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        val sql = """
            SELECT
                ${SlateNoteDbHelper.COL_ID},
                ${SlateNoteDbHelper.COL_TITLE},
                ${SlateNoteDbHelper.COL_BODY},
                ${SlateNoteDbHelper.COL_TAGS},
                ${SlateNoteDbHelper.COL_IS_PINNED},
                ${SlateNoteDbHelper.COL_IS_ARCHIVED},
                ${SlateNoteDbHelper.COL_IS_TRASHED},
                ${SlateNoteDbHelper.COL_CREATED_AT},
                ${SlateNoteDbHelper.COL_UPDATED_AT}
            FROM ${SlateNoteDbHelper.TABLE_NOTES}
            ORDER BY ${SlateNoteDbHelper.COL_CREATED_AT} ASC
        """.trimIndent()

        db.rawQuery(sql, null).use { cursor ->
            val list = ArrayList<NoteDetail>(cursor.count.coerceAtLeast(0))
            while (cursor.moveToNext()) {
                list.add(
                    NoteDetail(
                        id = cursor.getLong(0),
                        title = cursor.getString(1),
                        body = cursor.getString(2),
                        tags = cursor.getString(3),
                        isPinned = cursor.getInt(4) == 1,
                        isArchived = cursor.getInt(5) == 1,
                        isTrashed = cursor.getInt(6) == 1,
                        createdAt = cursor.getLong(7),
                        updatedAt = cursor.getLong(8)
                    )
                )
            }
            list
        }
    }

    /**
     * Merges backup notes without duplicating entries sharing identical (title, createdAt).
     * Returns the number of newly inserted notes.
     */
    suspend fun importNotes(notes: List<NoteDetail>): Int = withContext(Dispatchers.IO) {
        if (notes.isEmpty()) return@withContext 0
        val db = dbHelper.writableDatabase
        var inserted = 0
        runInTransaction(db) {
            notes.forEach { note ->
                val exists = db.rawQuery(
                    """
                    SELECT 1 FROM ${SlateNoteDbHelper.TABLE_NOTES}
                    WHERE ${SlateNoteDbHelper.COL_TITLE} = ? AND ${SlateNoteDbHelper.COL_CREATED_AT} = ?
                    LIMIT 1
                    """.trimIndent(),
                    arrayOf(note.title, note.createdAt.toString())
                ).use { cursor -> cursor.moveToFirst() }

                if (!exists) {
                    val values = ContentValues().apply {
                        put(SlateNoteDbHelper.COL_TITLE, note.title)
                        put(SlateNoteDbHelper.COL_BODY, note.body)
                        put(SlateNoteDbHelper.COL_TAGS, TagNormalizer.normalize(note.tags))
                        put(SlateNoteDbHelper.COL_IS_PINNED, if (note.isPinned) 1 else 0)
                        put(SlateNoteDbHelper.COL_IS_ARCHIVED, if (note.isArchived) 1 else 0)
                        put(SlateNoteDbHelper.COL_IS_TRASHED, if (note.isTrashed) 1 else 0)
                        put(SlateNoteDbHelper.COL_CREATED_AT, note.createdAt)
                        put(SlateNoteDbHelper.COL_UPDATED_AT, note.updatedAt)
                    }
                    db.insertOrThrow(SlateNoteDbHelper.TABLE_NOTES, null, values)
                    inserted++
                }
            }
        }
        inserted
    }

    fun close() {
        dbHelper.close()
    }

    private suspend fun updateFlagsBatch(
        ids: Collection<Long>,
        isArchived: Int?,
        isTrashed: Int?,
        isPinned: Int?,
        nowMs: Long
    ) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        val db = dbHelper.writableDatabase
        runInTransaction(db) {
            val values = ContentValues().apply {
                if (isArchived != null) put(SlateNoteDbHelper.COL_IS_ARCHIVED, isArchived)
                if (isTrashed != null) put(SlateNoteDbHelper.COL_IS_TRASHED, isTrashed)
                if (isPinned != null) put(SlateNoteDbHelper.COL_IS_PINNED, isPinned)
                put(SlateNoteDbHelper.COL_UPDATED_AT, nowMs)
            }
            ids.forEach { id ->
                db.update(
                    SlateNoteDbHelper.TABLE_NOTES,
                    values,
                    "${SlateNoteDbHelper.COL_ID} = ?",
                    arrayOf(id.toString())
                )
            }
        }
    }

    private fun updateFlags(
        id: Long,
        isArchived: Int?,
        isTrashed: Int?,
        isPinned: Int?,
        nowMs: Long
    ): Int {
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            if (isArchived != null) put(SlateNoteDbHelper.COL_IS_ARCHIVED, isArchived)
            if (isTrashed != null) put(SlateNoteDbHelper.COL_IS_TRASHED, isTrashed)
            if (isPinned != null) put(SlateNoteDbHelper.COL_IS_PINNED, isPinned)
            put(SlateNoteDbHelper.COL_UPDATED_AT, nowMs)
        }
        return db.update(
            SlateNoteDbHelper.TABLE_NOTES,
            values,
            "${SlateNoteDbHelper.COL_ID} = ?",
            arrayOf(id.toString())
        )
    }

    private inline fun runInTransaction(db: SQLiteDatabase, block: () -> Unit) {
        db.beginTransaction()
        try {
            block()
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun buildOrderBy(sortOrder: NoteSortOrder, alias: String): String {
        return when (sortOrder) {
            NoteSortOrder.PINNED_UPDATED_DESC ->
                "${alias}${SlateNoteDbHelper.COL_IS_PINNED} DESC, ${alias}${SlateNoteDbHelper.COL_UPDATED_AT} DESC"
            NoteSortOrder.UPDATED_DESC ->
                "${alias}${SlateNoteDbHelper.COL_UPDATED_AT} DESC"
            NoteSortOrder.CREATED_DESC ->
                "${alias}${SlateNoteDbHelper.COL_IS_PINNED} DESC, ${alias}${SlateNoteDbHelper.COL_CREATED_AT} DESC"
            NoteSortOrder.TITLE_ASC ->
                "${alias}${SlateNoteDbHelper.COL_IS_PINNED} DESC, ${alias}${SlateNoteDbHelper.COL_TITLE} COLLATE NOCASE ASC, ${alias}${SlateNoteDbHelper.COL_UPDATED_AT} DESC"
        }
    }

    private fun appendFilterClause(
        filter: NoteFilter,
        alias: String,
        whereClauses: MutableList<String>
    ) {
        when (filter) {
            NoteFilter.ACTIVE -> {
                whereClauses.add("${alias}${SlateNoteDbHelper.COL_IS_TRASHED} = 0")
                whereClauses.add("${alias}${SlateNoteDbHelper.COL_IS_ARCHIVED} = 0")
            }
            NoteFilter.ARCHIVED -> {
                whereClauses.add("${alias}${SlateNoteDbHelper.COL_IS_TRASHED} = 0")
                whereClauses.add("${alias}${SlateNoteDbHelper.COL_IS_ARCHIVED} = 1")
            }
            NoteFilter.TRASHED -> {
                whereClauses.add("${alias}${SlateNoteDbHelper.COL_IS_TRASHED} = 1")
            }
        }
    }

    private fun readSummaries(cursor: Cursor): List<NoteSummary> {
        val list = ArrayList<NoteSummary>(cursor.count.coerceAtLeast(0))
        while (cursor.moveToNext()) {
            list.add(
                NoteSummary(
                    id = cursor.getLong(0),
                    title = cursor.getString(1),
                    previewSnippet = cursor.getString(2),
                    tags = cursor.getString(3),
                    isPinned = cursor.getInt(4) == 1,
                    isArchived = cursor.getInt(5) == 1,
                    isTrashed = cursor.getInt(6) == 1,
                    updatedAt = cursor.getLong(7)
                )
            )
        }
        return list
    }

    companion object {
        const val SNIPPET_LENGTH = 160
        const val DEFAULT_TRASH_RETENTION_DAYS = 30L
    }
}
