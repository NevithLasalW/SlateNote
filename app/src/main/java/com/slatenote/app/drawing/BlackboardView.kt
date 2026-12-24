package com.slatenote.app.drawing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * High-performance 60fps BlackboardView using a hybrid single committedBitmap + active quadTo Path.
 */
class BlackboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onStateChangedListener: (() -> Unit)? = null

    private var committedBitmap: Bitmap? = null
    private var committedCanvas: Canvas? = null

    private val undoStack = DrawingUndoStack()
    private val strokes = mutableListOf<DrawStroke>()

    var bgStyle: BoardBgStyle = BoardBgStyle.BLACKBOARD
        set(value) {
            if (field != value) {
                field = value
                invalidate()
                if (!isLoading) onStateChangedListener?.invoke()
            }
        }

    var gridStyle: BoardGridStyle = BoardGridStyle.NONE
        set(value) {
            if (field != value) {
                field = value
                invalidate()
                if (!isLoading) onStateChangedListener?.invoke()
            }
        }

    private var isLoading = false

    var activeTool: DrawTool = DrawTool.PEN
    var activeColor: Int = Color.parseColor("#F5F5F5")
    var activeWidthDp: Float = 3.5f

    private val activePath = Path()
    private val activePoints = mutableListOf<StrokePoint>()
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var lineStartNorm: StrokePoint? = null
    private var lineEndNorm: StrokePoint? = null

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val pixelEraserPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }

    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1f * resources.displayMetrics.density
    }

    val canUndo: Boolean get() = undoStack.canUndo
    val canRedo: Boolean get() = undoStack.canRedo
    val hasStrokes: Boolean get() = strokes.isNotEmpty()

    init {
        undoStack.reset(emptyList())
    }

    fun loadDrawing(drawing: NoteDrawing?) {
        isLoading = true
        strokes.clear()
        if (drawing != null) {
            bgStyle = drawing.bgStyle
            gridStyle = drawing.gridStyle
            strokes.addAll(drawing.strokes)
        }
        undoStack.reset(strokes)
        rebakeCommittedBitmap()
        invalidate()
        isLoading = false
        onStateChangedListener?.invoke()
    }

    fun getCurrentStrokes(): List<DrawStroke> = strokes.toList()

    fun undo() {
        val restored = undoStack.undo() ?: return
        strokes.clear()
        strokes.addAll(restored)
        rebakeCommittedBitmap()
        invalidate()
        onStateChangedListener?.invoke()
    }

    fun redo() {
        val restored = undoStack.redo() ?: return
        strokes.clear()
        strokes.addAll(restored)
        rebakeCommittedBitmap()
        invalidate()
        onStateChangedListener?.invoke()
    }

    fun clearBoard() {
        if (strokes.isEmpty()) return
        strokes.clear()
        undoStack.push(strokes)
        rebakeCommittedBitmap()
        invalidate()
        onStateChangedListener?.invoke()
    }

    /**
     * Renders background + guide pattern + committed strokes into a new composite Bitmap.
     * Caller owns recycling the returned Bitmap.
     */
    fun renderSnapshotBitmap(): Bitmap {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        drawBoardSurface(canvas, w, h)
        committedBitmap?.let { bmp ->
            if (!bmp.isRecycled) {
                canvas.drawBitmap(bmp, 0f, 0f, null)
            }
        }
        return out
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        committedBitmap?.recycle()
        committedBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        committedCanvas = Canvas(committedBitmap!!)
        rebakeCommittedBitmap()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        committedCanvas = null
        committedBitmap?.recycle()
        committedBitmap = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        drawBoardSurface(canvas, width, height)
        committedBitmap?.let { bmp ->
            if (!bmp.isRecycled) {
                canvas.drawBitmap(bmp, 0f, 0f, null)
            }
        }

        if (activeTool == DrawTool.LINE && lineStartNorm != null && lineEndNorm != null) {
            configurePaintForTool(strokePaint, activeTool, activeColor, activeWidthDp, 255)
            canvas.drawLine(
                lineStartNorm!!.x * width,
                lineStartNorm!!.y * height,
                lineEndNorm!!.x * width,
                lineEndNorm!!.y * height,
                strokePaint
            )
        } else if (!activePath.isEmpty && activeTool != DrawTool.STROKE_ERASER && activeTool != DrawTool.PIXEL_ERASER) {
            val alpha = if (activeTool == DrawTool.HIGHLIGHTER) HIGHLIGHTER_ALPHA else 255
            val widthMult = if (activeTool == DrawTool.HIGHLIGHTER) HIGHLIGHTER_WIDTH_MULT else 1f
            configurePaintForTool(strokePaint, activeTool, activeColor, activeWidthDp * widthMult, alpha)
            canvas.drawPath(activePath, strokePaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (width <= 0 || height <= 0) return false
        val x = event.x.coerceIn(0f, width.toFloat())
        val y = event.y.coerceIn(0f, height.toFloat())
        val norm = StrokePoint(x / width.toFloat(), y / height.toFloat())

        if (activeTool == DrawTool.STROKE_ERASER) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE) {
                val hitIdx = StrokeHitTester.findHitStrokeIndex(strokes, norm)
                if (hitIdx >= 0) {
                    strokes.removeAt(hitIdx)
                    undoStack.push(strokes)
                    rebakeCommittedBitmap()
                    invalidate()
                    onStateChangedListener?.invoke()
                }
            }
            return true
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                activePoints.clear()
                activePoints.add(norm)
                if (activeTool == DrawTool.LINE) {
                    lineStartNorm = norm
                    lineEndNorm = norm
                } else {
                    activePath.reset()
                    activePath.moveTo(x, y)
                    lastRawX = x
                    lastRawY = y
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (activeTool == DrawTool.LINE) {
                    lineEndNorm = norm
                } else {
                    val midX = (lastRawX + x) / 2f
                    val midY = (lastRawY + y) / 2f
                    activePath.quadTo(lastRawX, lastRawY, midX, midY)
                    lastRawX = x
                    lastRawY = y
                    activePoints.add(norm)

                    if (activeTool == DrawTool.PIXEL_ERASER) {
                        pixelEraserPaint.strokeWidth = dpToPx(activeWidthDp * 2.5f)
                        committedCanvas?.drawPath(activePath, pixelEraserPaint)
                    }
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (activeTool == DrawTool.LINE) {
                    val start = lineStartNorm
                    val end = lineEndNorm ?: norm
                    if (start != null) {
                        val committed = DrawStroke(
                            color = activeColor,
                            strokeWidthDp = activeWidthDp,
                            alpha = 255,
                            tool = DrawTool.LINE,
                            points = listOf(start, end)
                        )
                        strokes.add(committed)
                        undoStack.push(strokes)
                        committedCanvas?.let { drawStrokeOnCanvas(it, committed) }
                    }
                    lineStartNorm = null
                    lineEndNorm = null
                } else {
                    activePath.lineTo(x, y)
                    activePoints.add(norm)
                    val thinned = DrawingSerializer.thinPoints(activePoints)
                    val alpha = if (activeTool == DrawTool.HIGHLIGHTER) HIGHLIGHTER_ALPHA else 255
                    val widthMult = when (activeTool) {
                        DrawTool.HIGHLIGHTER -> HIGHLIGHTER_WIDTH_MULT
                        DrawTool.PIXEL_ERASER -> 2.5f
                        else -> 1f
                    }
                    val committed = DrawStroke(
                        color = activeColor,
                        strokeWidthDp = activeWidthDp * widthMult,
                        alpha = alpha,
                        tool = activeTool,
                        points = thinned
                    )
                    strokes.add(committed)
                    undoStack.push(strokes)
                    committedCanvas?.let { drawStrokeOnCanvas(it, committed) }
                    activePath.reset()
                    activePoints.clear()
                }
                invalidate()
                onStateChangedListener?.invoke()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun rebakeCommittedBitmap() {
        val canvas = committedCanvas ?: return
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        for (stroke in strokes) {
            drawStrokeOnCanvas(canvas, stroke)
        }
    }

    private fun drawStrokeOnCanvas(canvas: Canvas, stroke: DrawStroke) {
        val pts = stroke.points
        if (pts.isEmpty() || width <= 0 || height <= 0) return

        val paint = if (stroke.tool == DrawTool.PIXEL_ERASER) {
            pixelEraserPaint.apply { strokeWidth = dpToPx(stroke.strokeWidthDp) }
        } else {
            configurePaintForTool(strokePaint, stroke.tool, stroke.color, stroke.strokeWidthDp, stroke.alpha)
            strokePaint
        }

        if (stroke.tool == DrawTool.LINE && pts.size >= 2) {
            canvas.drawLine(
                pts.first().x * width,
                pts.first().y * height,
                pts.last().x * width,
                pts.last().y * height,
                paint
            )
            return
        }

        if (pts.size == 1) {
            canvas.drawPoint(pts[0].x * width, pts[0].y * height, paint)
            return
        }

        val path = Path()
        var prevX = pts[0].x * width
        var prevY = pts[0].y * height
        path.moveTo(prevX, prevY)
        for (i in 1 until pts.size) {
            val curX = pts[i].x * width
            val curY = pts[i].y * height
            path.quadTo(prevX, prevY, (prevX + curX) / 2f, (prevY + curY) / 2f)
            prevX = curX
            prevY = curY
        }
        path.lineTo(prevX, prevY)
        canvas.drawPath(path, paint)
    }

    private fun configurePaintForTool(
        paint: Paint,
        tool: DrawTool,
        color: Int,
        widthDp: Float,
        alpha: Int
    ) {
        paint.color = color
        paint.alpha = alpha
        paint.strokeWidth = dpToPx(widthDp)
        paint.strokeCap = if (tool == DrawTool.HIGHLIGHTER) Paint.Cap.SQUARE else Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
    }

    private fun drawBoardSurface(canvas: Canvas, w: Int, h: Int) {
        canvas.drawColor(bgStyle.colorInt)
        if (gridStyle == BoardGridStyle.NONE || w <= 0 || h <= 0) return

        val isLight = bgStyle == BoardBgStyle.WHITEBOARD
        guidePaint.color = if (isLight) Color.argb(38, 0, 0, 0) else Color.argb(36, 255, 255, 255)
        val step = dpToPx(24f)

        when (gridStyle) {
            BoardGridStyle.LINES -> {
                var y = step
                while (y < h) {
                    canvas.drawLine(0f, y, w.toFloat(), y, guidePaint)
                    y += step
                }
            }
            BoardGridStyle.GRID -> {
                var x = step
                while (x < w) {
                    canvas.drawLine(x, 0f, x, h.toFloat(), guidePaint)
                    x += step
                }
                var y = step
                while (y < h) {
                    canvas.drawLine(0f, y, w.toFloat(), y, guidePaint)
                    y += step
                }
            }
            BoardGridStyle.DOTS -> {
                val radius = dpToPx(1.2f)
                var y = step
                while (y < h) {
                    var x = step
                    while (x < w) {
                        canvas.drawCircle(x, y, radius, guidePaint)
                        x += step
                    }
                    y += step
                }
            }
            BoardGridStyle.NONE -> Unit
        }
    }

    private fun dpToPx(dp: Float): Float = dp * resources.displayMetrics.density

    companion object {
        private const val HIGHLIGHTER_ALPHA = 90 // ~35%
        private const val HIGHLIGHTER_WIDTH_MULT = 3.2f
    }
}
