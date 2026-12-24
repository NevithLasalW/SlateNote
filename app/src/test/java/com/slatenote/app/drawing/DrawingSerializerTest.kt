package com.slatenote.app.drawing

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawingSerializerTest {

    @Test
    fun thinsDensePointsWhilePreservingEndpoints() {
        val raw = listOf(
            StrokePoint(0.0f, 0.0f),
            StrokePoint(0.001f, 0.001f), // too close -> dropped
            StrokePoint(0.05f, 0.05f),   // kept
            StrokePoint(0.051f, 0.051f), // too close -> dropped
            StrokePoint(0.5f, 0.5f)      // endpoint -> kept
        )
        val thinned = DrawingSerializer.thinPoints(raw, minNormalizedDistance = 0.005f)
        assertEquals(
            listOf(StrokePoint(0.0f, 0.0f), StrokePoint(0.05f, 0.05f), StrokePoint(0.5f, 0.5f)),
            thinned
        )
    }

    @Test
    fun serializesAndDeserializesNormalizedStrokes() {
        val strokes = listOf(
            DrawStroke(
                color = -1,
                strokeWidthDp = 4.0f,
                alpha = 255,
                tool = DrawTool.PEN,
                points = listOf(StrokePoint(0.1234f, 0.5678f), StrokePoint(0.9f, 0.8f))
            ),
            DrawStroke(
                color = -256,
                strokeWidthDp = 12.0f,
                alpha = 90,
                tool = DrawTool.HIGHLIGHTER,
                points = listOf(StrokePoint(0.2f, 0.3f), StrokePoint(0.7f, 0.3f))
            )
        )

        val json = DrawingSerializer.toJson(strokes)
        val restored = DrawingSerializer.fromJson(json)
        assertEquals(2, restored.size)
        assertEquals(DrawTool.PEN, restored[0].tool)
        assertEquals(0.1234f, restored[0].points[0].x, 0.0001f)
        assertEquals(DrawTool.HIGHLIGHTER, restored[1].tool)
        assertEquals(90, restored[1].alpha)
    }
}
