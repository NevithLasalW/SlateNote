package com.slatenote.app.pdf

/**
 * Parses 1-based user page range strings (e.g. "1-3, 5, 8-10") into sorted,
 * deduplicated 0-based page indices.
 */
sealed class PageRangeParseResult {
    data class Success(val zeroBasedPages: List<Int>) : PageRangeParseResult()
    data class Error(val message: String) : PageRangeParseResult()
}

object PdfPageRangeParser {

    fun parse(rawInput: String, totalPages: Int): PageRangeParseResult {
        if (totalPages <= 0) {
            return PageRangeParseResult.Error("PDF has no pages")
        }
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return PageRangeParseResult.Success((0 until totalPages).toList())
        }

        val selected = sortedSetOf<Int>()
        val parts = trimmed.split(',')
        for (rawPart in parts) {
            val part = rawPart.trim()
            if (part.isEmpty()) {
                return PageRangeParseResult.Error("Empty segment in page range")
            }

            if ('-' in part) {
                val bounds = part.split('-')
                if (bounds.size != 2) {
                    return PageRangeParseResult.Error("Invalid range: $part")
                }
                val start = bounds[0].trim().toIntOrNull()
                    ?: return PageRangeParseResult.Error("Invalid number in range: $part")
                val end = bounds[1].trim().toIntOrNull()
                    ?: return PageRangeParseResult.Error("Invalid number in range: $part")
                if (start < 1 || end < 1 || start > totalPages || end > totalPages) {
                    return PageRangeParseResult.Error("Range $part out of bounds (1-$totalPages)")
                }
                if (start > end) {
                    return PageRangeParseResult.Error("Reversed range: $part")
                }
                for (p in start..end) {
                    selected.add(p - 1)
                }
            } else {
                val pageNum = part.toIntOrNull()
                    ?: return PageRangeParseResult.Error("Invalid page number: $part")
                if (pageNum < 1 || pageNum > totalPages) {
                    return PageRangeParseResult.Error("Page $pageNum out of bounds (1-$totalPages)")
                }
                selected.add(pageNum - 1)
            }
        }

        return if (selected.isEmpty()) {
            PageRangeParseResult.Error("No pages selected")
        } else {
            PageRangeParseResult.Success(selected.toList())
        }
    }
}
