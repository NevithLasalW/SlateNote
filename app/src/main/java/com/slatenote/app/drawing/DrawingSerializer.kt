package com.slatenote.app.drawing

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.hypot

/**
 * Compact org.json serializer for normalized [0..1] vector strokes,
 * with distance-based point thinning to keep stroke JSON small and fast.
 */
object DrawingSerializer {

    fun thinPoints(
        points: List<StrokePoint>,
        minNormalizedDistance: Float = 0.003f
    ): List<StrokePoint> {
        if (points.size <= 2) return points
        val result = ArrayList<StrokePoint>(points.size)
        var lastKept = points.first()
        result.add(lastKept)

        for (i in 1 until points.size - 1) {
            val p = points[i]
            val dist = hypot((p.x - lastKept.x).toDouble(), (p.y - lastKept.y).toDouble()).toFloat()
            if (dist >= minNormalizedDistance) {
                result.add(p)
                lastKept = p
            }
        }
        result.add(points.last())
        return result
    }

    fun toJson(strokes: List<DrawStroke>): String {
        val root = JSONArray()
        for (stroke in strokes) {
            val ptsArray = JSONArray()
            for (pt in stroke.points) {
                ptsArray.put(round4(pt.x))
                ptsArray.put(round4(pt.y))
            }
            val obj = JSONObject().apply {
                put("c", stroke.color)
                put("w", stroke.strokeWidthDp.toDouble())
                put("a", stroke.alpha)
                put("t", stroke.tool.name)
                put("p", ptsArray)
            }
            root.put(obj)
        }
        return root.toString()
    }

    fun fromJson(rawJson: String): List<DrawStroke> {
        if (rawJson.isBlank()) return emptyList()
        val root = JSONArray(rawJson)
        val result = ArrayList<DrawStroke>(root.length())
        for (i in 0 until root.length()) {
            val obj = root.optJSONObject(i) ?: continue
            val toolName = obj.optString("t", DrawTool.PEN.name)
            val tool = try {
                DrawTool.valueOf(toolName)
            } catch (_: IllegalArgumentException) {
                DrawTool.PEN
            }
            val ptsArray = obj.optJSONArray("p") ?: continue
            val points = ArrayList<StrokePoint>(ptsArray.length() / 2)
            var idx = 0
            while (idx + 1 < ptsArray.length()) {
                val x = ptsArray.optDouble(idx, 0.0).toFloat()
                val y = ptsArray.optDouble(idx + 1, 0.0).toFloat()
                points.add(StrokePoint(x, y))
                idx += 2
            }
            if (points.isNotEmpty()) {
                result.add(
                    DrawStroke(
                        color = obj.optInt("c", -1),
                        strokeWidthDp = obj.optDouble("w", 3.0).toFloat(),
                        alpha = obj.optInt("a", 255),
                        tool = tool,
                        points = points
                    )
                )
            }
        }
        return result
    }

    private fun round4(value: Float): Double {
        return kotlin.math.round(value * 10000.0) / 10000.0
    }
}
