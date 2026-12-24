package com.slatenote.app.drawing

import org.junit.Assert.assertEquals
import org.junit.Test

class StrokeHitTesterTest {

    @Test
    fun hitsTopMostStrokeWithinRadiusAndSkipsErasers() {
        val strokes = listOf(
            DrawStroke(-1, 3f, 255, DrawTool.PEN, listOf(StrokePoint(0.1f, 0.5f), StrokePoint(0.9f, 0.5f))),
            DrawStroke(-1, 3f, 255, DrawTool.LINE, listOf(StrokePoint(0.2f, 0.2f), StrokePoint(0.8f, 0.8f))),
            DrawStroke(0, 8f, 255, DrawTool.PIXEL_ERASER, listOf(StrokePoint(0.5f, 0.5f)))
        )

        // (0.5, 0.5) hits both PEN and LINE, should return top-most LINE (index 1) and ignore PIXEL_ERASER (index 2)
        assertEquals(1, StrokeHitTester.findHitStrokeIndex(strokes, StrokePoint(0.5f, 0.5f)))

        // (0.15, 0.51) hits only PEN (index 0)
        assertEquals(0, StrokeHitTester.findHitStrokeIndex(strokes, StrokePoint(0.15f, 0.51f)))

        // Far away returns -1
        assertEquals(-1, StrokeHitTester.findHitStrokeIndex(strokes, StrokePoint(0.1f, 0.9f)))
    }
}
