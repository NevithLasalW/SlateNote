package com.slatenote.app.data

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Zero-permission Storage Access Framework backup & export utility using built-in org.json.
 * All file I/O runs strictly on Dispatchers.IO.
 */
object BackupManager {

    private const val BACKUP_VERSION = 1

    fun toJson(notes: List<NoteDetail>, exportedAtMs: Long = System.currentTimeMillis()): String {
        val array = JSONArray()
        notes.forEach { note ->
            val obj = JSONObject().apply {
                put("title", note.title)
                put("body", note.body)
                put("tags", note.tags)
                put("isPinned", note.isPinned)
                put("isArchived", note.isArchived)
                put("isTrashed", note.isTrashed)
                put("createdAt", note.createdAt)
                put("updatedAt", note.updatedAt)
            }
            array.put(obj)
        }
        return JSONObject().apply {
            put("version", BACKUP_VERSION)
            put("exportedAt", exportedAtMs)
            put("notes", array)
        }.toString(2)
    }

    fun fromJson(json: String): List<NoteDetail> {
        val root = JSONObject(json)
        val array = root.optJSONArray("notes") ?: return emptyList()
        val result = ArrayList<NoteDetail>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            result.add(
                NoteDetail(
                    id = 0L,
                    title = obj.optString("title", ""),
                    body = obj.optString("body", ""),
                    tags = obj.optString("tags", ""),
                    isPinned = obj.optBoolean("isPinned", false),
                    isArchived = obj.optBoolean("isArchived", false),
                    isTrashed = obj.optBoolean("isTrashed", false),
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                )
            )
        }
        return result
    }

    suspend fun exportJsonBackup(
        resolver: ContentResolver,
        destUri: Uri,
        repository: NoteRepository
    ): Int = withContext(Dispatchers.IO) {
        val allNotes = repository.exportAllDetails()
        val json = toJson(allNotes)
        resolver.openOutputStream(destUri)?.use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
        } ?: throw IOException("Unable to open backup output stream: $destUri")
        allNotes.size
    }

    suspend fun importJsonBackup(
        resolver: ContentResolver,
        srcUri: Uri,
        repository: NoteRepository
    ): Int = withContext(Dispatchers.IO) {
        val rawJson = resolver.openInputStream(srcUri)?.use { input ->
            input.bufferedReader(Charsets.UTF_8).readText()
        } ?: throw IOException("Unable to open backup input stream: $srcUri")
        val notes = fromJson(rawJson)
        repository.importNotes(notes)
    }

    suspend fun exportSingleNote(
        resolver: ContentResolver,
        destUri: Uri,
        title: String,
        body: String,
        tags: String,
        asMarkdown: Boolean
    ): Unit = withContext(Dispatchers.IO) {
        val content = buildString {
            val cleanTitle = title.trim()
            if (asMarkdown) {
                if (cleanTitle.isNotEmpty()) {
                    append("# ").append(cleanTitle).append("\n\n")
                }
                val normalizedTags = TagNormalizer.normalize(tags)
                if (normalizedTags.isNotEmpty()) {
                    append("Tags: ")
                    append(normalizedTags.split(',').joinToString(" ") { "#$it" })
                    append("\n\n")
                }
                append(body)
            } else {
                if (cleanTitle.isNotEmpty()) {
                    append(cleanTitle).append("\n\n")
                }
                val normalizedTags = TagNormalizer.normalize(tags)
                if (normalizedTags.isNotEmpty()) {
                    append("Tags: ").append(normalizedTags).append("\n\n")
                }
                append(body)
            }
        }
        resolver.openOutputStream(destUri)?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        } ?: throw IOException("Unable to open export output stream: $destUri")
    }
}
