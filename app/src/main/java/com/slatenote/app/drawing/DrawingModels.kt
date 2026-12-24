package com.slatenote.app.drawing

import android.graphics.Color

enum class BoardBgStyle(val colorInt: Int, val label: String) {
    BLACKBOARD(Color.parseColor("#14241B"), "Classic Chalkboard"),
    SLATE(Color.parseColor("#161B22"), "Dark Slate"),
    AMOLED(Color.parseColor("#000000"), "AMOLED Black"),
    WHITEBOARD(Color.parseColor("#FFFFFF"), "Whiteboard")
}

enum class BoardGridStyle(val label: String) {
    NONE("Blank"),
    LINES("Ruled Lines"),
    GRID("Math Grid"),
    DOTS("Dot Grid")
}

enum class DrawTool {
    PEN,
    HIGHLIGHTER,
    LINE,
    STROKE_ERASER,
    PIXEL_ERASER
}

/**
 * Normalized [0..1] point so sketches scale cleanly across screen sizes and orientations.
 */
data class StrokePoint(
    val x: Float,
    val y: Float
)

data class DrawStroke(
    val color: Int,
    val strokeWidthDp: Float,
    val alpha: Int,
    val tool: DrawTool,
    val points: List<StrokePoint>
)

data class NoteDrawing(
    val noteId: Long,
    val bgStyle: BoardBgStyle,
    val gridStyle: BoardGridStyle,
    val strokes: List<DrawStroke>,
    val updatedAt: Long
)
