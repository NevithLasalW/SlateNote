package com.slatenote.app.data

/**
 * Lightweight list projection. Never holds the full note body—only a 160-character SQL SUBSTR.
 */
data class NoteSummary(
    val id: Long,
    val title: String,
    val previewSnippet: String,
    val tags: String,
    val isPinned: Boolean,
    val isArchived: Boolean,
    val isTrashed: Boolean,
    val updatedAt: Long
)

/**
 * Full note payload loaded only when opening a note in the editor.
 */
data class NoteDetail(
    val id: Long,
    val title: String,
    val body: String,
    val tags: String,
    val isPinned: Boolean,
    val isArchived: Boolean,
    val isTrashed: Boolean,
    val createdAt: Long,
    val updatedAt: Long
)

enum class NoteFilter {
    ACTIVE,
    ARCHIVED,
    TRASHED
}

enum class NoteSortOrder {
    PINNED_UPDATED_DESC,
    UPDATED_DESC,
    CREATED_DESC,
    TITLE_ASC
}
