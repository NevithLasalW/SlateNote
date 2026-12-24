package com.slatenote.app.pdf

import kotlin.math.roundToInt

/**
 * Pure Kotlin DPI and thumbnail scaling helpers for PDF points (1/72 inch).
 */
object PdfRenderScale {

    private const val POINTS_PER_INCH = 72f

    fun pointsToPixels(points: Int, dpi: Int): Int {
        if (points <= 0 || dpi <= 0) return 1
        return ((points * dpi) / POINTS_PER_INCH).roundToInt().coerceAtLeast(1)
    }

    fun scaleHeightForWidth(pageWidthPt: Int, pageHeightPt: Int, targetWidthPx: Int): Int {
        if (pageWidthPt <= 0 || pageHeightPt <= 0 || targetWidthPx <= 0) return 1
        return ((pageHeightPt.toFloat() / pageWidthPt.toFloat()) * targetWidthPx)
            .roundToInt()
            .coerceAtLeast(1)
    }
}
