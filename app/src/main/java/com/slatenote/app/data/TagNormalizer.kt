package com.slatenote.app.data

/**
 * Normalizes comma-separated tags into lowercase, trimmed, deduplicated tokens.
 */
object TagNormalizer {

    fun normalize(rawTags: String): String {
        if (rawTags.isBlank()) return ""
        return rawTags
            .split(',')
            .asSequence()
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(",")
    }
}
