package com.slatenote.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * SQLiteOpenHelper configured with Write-Ahead Logging (WAL) and an FTS4 virtual table
 * kept automatically in sync with the primary notes table via SQLite FTS4 external-content triggers.
 */
class SlateNoteDbHelper(
    context: Context,
    dbName: String = DATABASE_NAME
) : SQLiteOpenHelper(context.applicationContext, dbName, null, DATABASE_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
        db.rawQuery("PRAGMA journal_mode=WAL;", null).use { cursor ->
            cursor.moveToFirst()
        }
        db.execSQL("PRAGMA synchronous=NORMAL;")
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_NOTES (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_TITLE TEXT NOT NULL DEFAULT '',
                $COL_BODY TEXT NOT NULL DEFAULT '',
                $COL_TAGS TEXT NOT NULL DEFAULT '',
                $COL_IS_PINNED INTEGER NOT NULL DEFAULT 0,
                $COL_IS_ARCHIVED INTEGER NOT NULL DEFAULT 0,
                $COL_IS_TRASHED INTEGER NOT NULL DEFAULT 0,
                $COL_CREATED_AT INTEGER NOT NULL,
                $COL_UPDATED_AT INTEGER NOT NULL
            );
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE INDEX idx_notes_list ON $TABLE_NOTES (
                $COL_IS_TRASHED,
                $COL_IS_ARCHIVED,
                $COL_IS_PINNED DESC,
                $COL_UPDATED_AT DESC
            );
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE VIRTUAL TABLE $TABLE_NOTES_FTS USING fts4(
                content="$TABLE_NOTES",
                $COL_TITLE,
                $COL_BODY,
                $COL_TAGS
            );
            """.trimIndent()
        )

        createFtsTriggers(db)
        createDrawingsTable(db)
        createNoteImagesTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("DROP TRIGGER IF EXISTS notes_ai;")
            db.execSQL("DROP TRIGGER IF EXISTS notes_ad;")
            db.execSQL("DROP TRIGGER IF EXISTS notes_au;")
            db.execSQL("DROP TRIGGER IF EXISTS notes_bd;")
            db.execSQL("DROP TRIGGER IF EXISTS notes_bu;")
            createFtsTriggers(db)
            db.execSQL("INSERT INTO $TABLE_NOTES_FTS($TABLE_NOTES_FTS) VALUES('rebuild');")
        }
        if (oldVersion < 3) {
            createDrawingsTable(db)
        }
        if (oldVersion < 4) {
            createNoteImagesTable(db)
        }
    }

    private fun createNoteImagesTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_NOTE_IMAGES (
                $COL_IMG_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_IMG_NOTE_ID INTEGER NOT NULL,
                $COL_IMG_FILE_PATH TEXT NOT NULL,
                $COL_CREATED_AT INTEGER NOT NULL,
                FOREIGN KEY($COL_IMG_NOTE_ID) REFERENCES $TABLE_NOTES($COL_ID) ON DELETE CASCADE
            );
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_note_images_note ON $TABLE_NOTE_IMAGES ($COL_IMG_NOTE_ID);")
    }

    private fun createDrawingsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_NOTE_DRAWINGS (
                $COL_DRAWING_NOTE_ID INTEGER PRIMARY KEY,
                $COL_BG_STYLE TEXT NOT NULL DEFAULT 'BLACKBOARD',
                $COL_GRID_STYLE TEXT NOT NULL DEFAULT 'NONE',
                $COL_STROKES_JSON TEXT NOT NULL DEFAULT '[]',
                $COL_UPDATED_AT INTEGER NOT NULL,
                FOREIGN KEY($COL_DRAWING_NOTE_ID) REFERENCES $TABLE_NOTES($COL_ID) ON DELETE CASCADE
            );
            """.trimIndent()
        )
    }

    private fun createFtsTriggers(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TRIGGER notes_ai AFTER INSERT ON $TABLE_NOTES BEGIN
                INSERT INTO $TABLE_NOTES_FTS(docid, $COL_TITLE, $COL_BODY, $COL_TAGS)
                VALUES (new.$COL_ID, new.$COL_TITLE, new.$COL_BODY, new.$COL_TAGS);
            END;
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TRIGGER notes_bd BEFORE DELETE ON $TABLE_NOTES BEGIN
                DELETE FROM $TABLE_NOTES_FTS WHERE docid = old.$COL_ID;
            END;
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TRIGGER notes_bu BEFORE UPDATE ON $TABLE_NOTES BEGIN
                DELETE FROM $TABLE_NOTES_FTS WHERE docid = old.$COL_ID;
            END;
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TRIGGER notes_au AFTER UPDATE ON $TABLE_NOTES BEGIN
                INSERT INTO $TABLE_NOTES_FTS(docid, $COL_TITLE, $COL_BODY, $COL_TAGS)
                VALUES (new.$COL_ID, new.$COL_TITLE, new.$COL_BODY, new.$COL_TAGS);
            END;
            """.trimIndent()
        )
    }

    companion object {
        const val DATABASE_NAME = "slatenote.db"
        const val DATABASE_VERSION = 4

        const val TABLE_NOTES = "notes"
        const val TABLE_NOTES_FTS = "notes_fts"
        const val TABLE_NOTE_DRAWINGS = "note_drawings"
        const val TABLE_NOTE_IMAGES = "note_images"

        const val COL_ID = "id"
        const val COL_TITLE = "title"
        const val COL_BODY = "body"
        const val COL_TAGS = "tags"
        const val COL_IS_PINNED = "is_pinned"
        const val COL_IS_ARCHIVED = "is_archived"
        const val COL_IS_TRASHED = "is_trashed"
        const val COL_CREATED_AT = "created_at"
        const val COL_UPDATED_AT = "updated_at"

        const val COL_DRAWING_NOTE_ID = "note_id"
        const val COL_BG_STYLE = "bg_style"
        const val COL_GRID_STYLE = "grid_style"
        const val COL_STROKES_JSON = "strokes_json"

        const val COL_IMG_ID = "id"
        const val COL_IMG_NOTE_ID = "note_id"
        const val COL_IMG_FILE_PATH = "file_path"
    }
}
