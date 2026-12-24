package com.slatenote.app.editor

/**
 * Computes live word and character counts for the editor status strip.
 */
data class TextStats(
    val words: Int,
    val chars: Int
)

object TextStatsCalculator {

    private val WHITESPACE_REGEX = Regex("\\s+")

    fun compute(body: String): TextStats {
        val chars = body.length
        val trimmed = body.trim()
        val words = if (trimmed.isEmpty()) 0 else trimmed.split(WHITESPACE_REGEX).size
        return TextStats(words = words, chars = chars)
    }
}
