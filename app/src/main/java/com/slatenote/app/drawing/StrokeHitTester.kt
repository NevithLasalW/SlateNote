package com.slatenote.app.drawing

import kotlin.math.hypot

/**
 * Pure Kotlin geometry helpers for Stroke Eraser hit-testing in normalized [0..1] space.
 */
object StrokeHitTester {

    fun distancePointToSegment(
        px: Float,
        py: Float,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float
    ): Float {
        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        if (lenSq <= 1e-10f) {
            return hypot((px - ax).toDouble(), (py - ay).toDouble()).toFloat()
        }
        val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = ax + t * dx
        val projY = ay + t * dy
        return hypot((px - projX).toDouble(), (py - projY).toDouble()).toFloat()
    }

    /**
     * Returns the index of the top-most drawable stroke within [hitRadiusNorm] of [touchPoint],
     * or -1 if no stroke is hit.
     */
    fun findHitStrokeIndex(
        strokes: List<DrawStroke>,
        touchPoint: StrokePoint,
        hitRadiusNorm: Float = 0.025f
    ): Int {
        for (i in strokes.indices.reversed()) {
            val stroke = strokes[i]
            if (stroke.tool == DrawTool.PIXEL_ERASER || stroke.tool == DrawTool.STROKE_ERASER) {
                continue
            }
            val pts = stroke.points
            if (pts.isEmpty()) continue
            if (pts.size == 1) {
                val d = hypot(
                    (touchPoint.x - pts[0].x).toDouble(),
                    (touchPoint.y - pts[0].y).toDouble()
                ).toFloat()
                if (d <= hitRadiusNorm) return i
                continue
            }
            for (j in 0 until pts.size - 1) {
                val a = pts[j]
                val b = pts[j + 1]
                if (distancePointToSegment(touchPoint.x, touchPoint.y, a.x, a.y, b.x, b.y) <= hitRadiusNorm) {
                    return i
                }
            }
        }
        return -1
    }
}
