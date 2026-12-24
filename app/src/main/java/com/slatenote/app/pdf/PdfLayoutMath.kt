package com.slatenote.app.pdf

/**
 * Pure Kotlin math helpers for bitmap subsampling, aspect-ratio page fitting,
 * and line-boundary multi-page pagination.
 */
data class PdfRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

data class PageLineRange(
    val startLine: Int,
    val endLineExclusive: Int
)

object PdfLayoutMath {

    /**
     * Computes power-of-two inSampleSize so the decoded longest edge is <= [maxEdgePx].
     */
    fun calculateInSampleSize(srcWidth: Int, srcHeight: Int, maxEdgePx: Int): Int {
        if (srcWidth <= 0 || srcHeight <= 0 || maxEdgePx <= 0) return 1
        var inSampleSize = 1
        val longest = maxOf(srcWidth, srcHeight)
        while (longest / inSampleSize > maxEdgePx) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    /**
     * Computes a centered aspect-ratio-preserving rectangle inside ([pageWidth], [pageHeight])
     * respecting [marginPt] on all four sides.
     */
    fun computeFitRect(
        imageWidth: Int,
        imageHeight: Int,
        pageWidth: Int,
        pageHeight: Int,
        marginPt: Float
    ): PdfRect {
        if (imageWidth <= 0 || imageHeight <= 0 || pageWidth <= 0 || pageHeight <= 0) {
            return PdfRect(0f, 0f, 0f, 0f)
        }
        val availW = (pageWidth - marginPt * 2f).coerceAtLeast(1f)
        val availH = (pageHeight - marginPt * 2f).coerceAtLeast(1f)
        val scale = minOf(availW / imageWidth.toFloat(), availH / imageHeight.toFloat())
        val drawW = imageWidth * scale
        val drawH = imageHeight * scale
        val left = marginPt + (availW - drawW) / 2f
        val top = marginPt + (availH - drawH) / 2f
        return PdfRect(left, top, left + drawW, top + drawH)
    }

    /**
     * Splits [lineHeights] across pages without breaking a line across a page boundary.
     */
    fun paginateLineHeights(
        lineHeights: List<Float>,
        firstPageUsableHeight: Float,
        nextPageUsableHeight: Float
    ): List<PageLineRange> {
        if (lineHeights.isEmpty()) {
            return listOf(PageLineRange(0, 0))
        }

        val pages = mutableListOf<PageLineRange>()
        var startLine = 0
        var usedHeight = 0f
        var maxHeight = firstPageUsableHeight.coerceAtLeast(1f)

        for (i in lineHeights.indices) {
            val h = lineHeights[i].coerceAtLeast(0f)
            if (i > startLine && usedHeight + h > maxHeight) {
                pages.add(PageLineRange(startLine, i))
                startLine = i
                usedHeight = h
                maxHeight = nextPageUsableHeight.coerceAtLeast(1f)
            } else {
                usedHeight += h
            }
        }
        pages.add(PageLineRange(startLine, lineHeights.size))
        return pages
    }
}
