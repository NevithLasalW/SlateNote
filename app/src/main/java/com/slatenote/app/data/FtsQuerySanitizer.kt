package com.slatenote.app.data

/**
 * Converts raw user search input into a safe FTS4 MATCH expression with prefix tokens.
 */
object FtsQuerySanitizer {

    private val NON_TOKEN_REGEX = Regex("[^\\p{L}\\p{N}_]+")

    fun buildPrefixQuery(rawQuery: String): String {
        val tokens = rawQuery
            .trim()
            .split(NON_TOKEN_REGEX)
            .filter { it.isNotEmpty() }

        if (tokens.isEmpty()) return ""
        return tokens.joinToString(separator = " ") { "$it*" }
    }
}
