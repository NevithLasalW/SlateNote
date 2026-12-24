package com.slatenote.app.ui

import android.content.Context
import android.graphics.Matrix
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView

/**
 * Lightweight AppCompatImageView supporting pinch-to-zoom and double-tap 2x zoom.
 */
class ZoomableImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatImageView(context, attrs, defStyleAttr) {

    private val zoomMatrix = Matrix()
    private var currentScale = 1f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var isDragging = false

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val targetScale = (currentScale * detector.scaleFactor).coerceIn(1f, 3f)
                val factor = targetScale / currentScale
                currentScale = targetScale
                zoomMatrix.postScale(factor, factor, detector.focusX, detector.focusY)
                if (currentScale <= 1.01f) {
                    resetZoom()
                } else {
                    scaleType = ScaleType.MATRIX
                    imageMatrix = zoomMatrix
                }
                return true
            }
        }
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (currentScale > 1.05f) {
                    resetZoom()
                } else {
                    currentScale = 2f
                    zoomMatrix.reset()
                    zoomMatrix.postScale(2f, 2f, e.x, e.y)
                    scaleType = ScaleType.MATRIX
                    imageMatrix = zoomMatrix
                }
                return true
            }
        }
    )

    fun resetZoom() {
        currentScale = 1f
        zoomMatrix.reset()
        scaleType = ScaleType.FIT_CENTER
        imageMatrix = null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)

        if (currentScale > 1.05f) {
            parent?.requestDisallowInterceptTouchEvent(true)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastTouchX = event.x
                    lastTouchY = event.y
                    isDragging = true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (isDragging && !scaleDetector.isInProgress) {
                        val dx = event.x - lastTouchX
                        val dy = event.y - lastTouchY
                        zoomMatrix.postTranslate(dx, dy)
                        imageMatrix = zoomMatrix
                        lastTouchX = event.x
                        lastTouchY = event.y
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDragging = false
                }
            }
            return true
        }

        parent?.requestDisallowInterceptTouchEvent(false)
        return true
    }
}
