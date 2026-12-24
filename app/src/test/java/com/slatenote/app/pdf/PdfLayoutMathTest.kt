package com.slatenote.app.pdf

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfLayoutMathTest {

    @Test
    fun calculatesPowerOfTwoInSampleSizeAcrossQualityTiers() {
        // 4000x3000 -> High (1800): 4000/2=2000 (>1800), 4000/4=1000 (<=1800) => 4
        assertEquals(4, PdfLayoutMath.calculateInSampleSize(4000, 3000, ImagePdfQuality.HIGH.maxEdgePx))

        // 2800x2100 -> Balanced (1400): 2800/2=1400 (<=1400) => 2
        assertEquals(2, PdfLayoutMath.calculateInSampleSize(2800, 2100, ImagePdfQuality.BALANCED.maxEdgePx))

        // 4000x3000 -> Compact (1000): 4000/4=1000 (<=1000) => 4
        assertEquals(4, PdfLayoutMath.calculateInSampleSize(4000, 3000, ImagePdfQuality.COMPACT.maxEdgePx))

        // 1920x1080 -> Thumbnail (240): 1920/8=240 => 8
        assertEquals(8, PdfLayoutMath.calculateInSampleSize(1920, 1080, 240))
    }

    @Test
    fun computesCenteredAspectRatioFitRectWithMargins() {
        // Landscape 2000x1000 into A4 (595x842) with Standard 36pt margin:
        // availW = 595 - 72 = 523, availH = 842 - 72 = 770
        // scale = min(523/2000, 770/1000) = 0.2615 -> drawW = 523, drawH = 261.5
        val rect = PdfLayoutMath.computeFitRect(
            imageWidth = 2000,
            imageHeight = 1000,
            pageWidth = PdfPageSize.A4.widthPt,
            pageHeight = PdfPageSize.A4.heightPt,
            marginPt = PdfMargin.STANDARD.marginPt
        )
        assertEquals(36f, rect.left, 0.01f)
        assertEquals(523f, rect.width, 0.01f)
        assertEquals(261.5f, rect.height, 0.01f)
        assertEquals(36f + (770f - 261.5f) / 2f, rect.top, 0.01f)

        // Portrait 1000x2000 into Letter (612x792) with None (0pt) margin:
        // scale = min(612/1000, 792/2000) = 0.396 -> drawW = 396, drawH = 792
        val letterRect = PdfLayoutMath.computeFitRect(
            imageWidth = 1000,
            imageHeight = 2000,
            pageWidth = PdfPageSize.LETTER.widthPt,
            pageHeight = PdfPageSize.LETTER.heightPt,
            marginPt = PdfMargin.NONE.marginPt
        )
        assertEquals(0f, letterRect.top, 0.01f)
        assertEquals(792f, letterRect.height, 0.01f)
        assertEquals(396f, letterRect.width, 0.01f)
        assertEquals((612f - 396f) / 2f, letterRect.left, 0.01f)
    }

    @Test
    fun paginatesLineHeightsAcrossPagesWithoutSplittingLines() {
        val lineHeights = List(10) { 20f } // 200pt total
        // First page fits 50pt (2 lines = 40pt), next pages fit 70pt (3 lines = 60pt)
        val pages = PdfLayoutMath.paginateLineHeights(
            lineHeights = lineHeights,
            firstPageUsableHeight = 50f,
            nextPageUsableHeight = 70f
        )

        assertEquals(
            listOf(
                PageLineRange(0, 2),
                PageLineRange(2, 5),
                PageLineRange(5, 8),
                PageLineRange(8, 10)
            ),
            pages
        )
    }

    @Test
    fun formatsChecklistPrefixesForPdf() {
        val input = "[ ] Buy milk\n[x] Send email\nPlain line"
        val expected = "☐ Buy milk\n☑ Send email\nPlain line"
        assertEquals(expected, NotePdfExporter.formatChecklistPrefixes(input))
    }
}
