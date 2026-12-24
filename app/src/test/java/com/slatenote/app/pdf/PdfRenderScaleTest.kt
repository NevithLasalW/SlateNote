package com.slatenote.app.pdf

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfRenderScaleTest {

    @Test
    fun scalesPdfPointsToDpiPixelsAccurately() {
        // A4 = 595 x 842 pt
        // At 72 DPI => 595 x 842 px
        assertEquals(595, PdfRenderScale.pointsToPixels(595, 72))
        assertEquals(842, PdfRenderScale.pointsToPixels(842, 72))

        // At 150 DPI => 595 * 150 / 72 = 1239.58 -> 1240
        assertEquals(1240, PdfRenderScale.pointsToPixels(595, 150))

        // At 96 DPI => 595 * 96 / 72 = 793.33 -> 793
        assertEquals(793, PdfRenderScale.pointsToPixels(595, 96))
    }

    @Test
    fun scalesThumbnailHeightPreservingAspectRatio() {
        // 600 x 800 pt scaled to 180 px width => 240 px height
        assertEquals(240, PdfRenderScale.scaleHeightForWidth(600, 800, 180))
    }
}
