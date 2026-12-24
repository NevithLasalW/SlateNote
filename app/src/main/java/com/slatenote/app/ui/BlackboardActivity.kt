package com.slatenote.app.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.slatenote.app.R
import com.slatenote.app.SlateNoteApp
import com.slatenote.app.databinding.ActivityBlackboardBinding
import com.slatenote.app.drawing.BoardBgStyle
import com.slatenote.app.drawing.BoardGridStyle
import com.slatenote.app.drawing.DrawTool
import com.slatenote.app.drawing.SketchFileStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

class BlackboardActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBlackboardBinding
    private val app by lazy { application as SlateNoteApp }
    private val sketchStore by lazy { SketchFileStore(this) }
    private val persistScope = CoroutineScope(Dispatchers.IO)
    private val saveMutex = Mutex()
    private var autoSaveJob: Job? = null
    private var isInitialized = false

    private var noteId: Long = -1L
    private var eraserIsStroke = true
    private var selectedColorIndex = 0
    private val colorViews = mutableListOf<View>()

    private val paletteColors = intArrayOf(
        Color.parseColor("#F5F5F5"), // Chalk White
        Color.parseColor("#FFE066"), // Chalk Yellow
        Color.parseColor("#4DD0E1"), // Sky Cyan
        Color.parseColor("#FF6B6B"), // Coral Red
        Color.parseColor("#69F0AE"), // Mint Green
        Color.parseColor("#FFB74D"), // Warm Orange
        Color.parseColor("#CE93D8"), // Soft Violet
        Color.parseColor("#1A1A1A")  // Ink Black
    )

    private val exportPngLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("image/png")
    ) { destUri ->
        if (destUri != null) {
            val snapshot = binding.blackboardView.renderSnapshotBitmap()
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        contentResolver.openOutputStream(destUri)?.use { out ->
                            snapshot.compress(Bitmap.CompressFormat.PNG, 100, out)
                        } ?: throw IOException("Unable to open PNG stream")
                    }
                    Toast.makeText(this@BlackboardActivity, R.string.board_export_done, Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(
                        this@BlackboardActivity,
                        getString(R.string.export_note_error, e.message ?: "Unknown"),
                        Toast.LENGTH_LONG
                    ).show()
                } finally {
                    snapshot.recycle()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this, app.preferences.themeMode)
        super.onCreate(savedInstanceState)
        binding = ActivityBlackboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        noteId = intent.getLongExtra(EXTRA_NOTE_ID, -1L)
        if (noteId <= 0L) {
            finishNoAnim()
            return
        }

        setupTopBar()
        setupTools()
        setupPalette()

        binding.blackboardView.onStateChangedListener = {
            updateUndoRedoButtons()
            if (isInitialized) {
                scheduleAutoSave()
            }
        }

        lifecycleScope.launch {
            val existing = app.repository.getDrawing(noteId)
            binding.blackboardView.loadDrawing(existing)
            if (existing?.bgStyle == BoardBgStyle.WHITEBOARD && selectedColorIndex == 0) {
                selectColor(7) // Ink Black default on Whiteboard
            }
            isInitialized = true
            updateUndoRedoButtons()
            binding.tvSaveStatus.setText(R.string.status_saved)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishNoAnim()
            }
        })
    }

    override fun onPause() {
        super.onPause()
        flushSaveAsync()
    }

    private fun setupTopBar() {
        binding.btnBack.setOnClickListener { finishNoAnim() }
        binding.btnUndo.setOnClickListener { binding.blackboardView.undo() }
        binding.btnRedo.setOnClickListener { binding.blackboardView.redo() }
        binding.btnBoardStyle.setOnClickListener { showBoardStyleDialog() }
        binding.btnExportPng.setOnClickListener {
            exportPngLauncher.launch("sketch_${System.currentTimeMillis()}.png")
        }
        binding.btnClear.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.board_clear_title)
                .setMessage(R.string.board_clear_msg)
                .setPositiveButton(R.string.board_clear) { _, _ ->
                    binding.blackboardView.clearBoard()
                }
                .setNegativeButton(R.string.dialog_cancel, null)
                .show()
        }
    }

    private fun setupTools() {
        binding.btnToolPen.setOnClickListener { selectTool(DrawTool.PEN) }
        binding.btnToolHighlighter.setOnClickListener { selectTool(DrawTool.HIGHLIGHTER) }
        binding.btnToolLine.setOnClickListener { selectTool(DrawTool.LINE) }
        binding.btnToolEraser.setOnClickListener {
            val current = binding.blackboardView.activeTool
            if (current == DrawTool.STROKE_ERASER || current == DrawTool.PIXEL_ERASER) {
                eraserIsStroke = !eraserIsStroke
            }
            selectTool(if (eraserIsStroke) DrawTool.STROKE_ERASER else DrawTool.PIXEL_ERASER)
        }

        binding.btnSizeFine.setOnClickListener { setThicknessPreset(2f, 0) }
        binding.btnSizeMed.setOnClickListener { setThicknessPreset(4f, 1) }
        binding.btnSizeThick.setOnClickListener { setThicknessPreset(8f, 2) }

        binding.seekThickness.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    binding.blackboardView.activeWidthDp = (progress + 1).toFloat()
                    updateThicknessPresetHighlight(-1)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        selectTool(DrawTool.PEN)
        setThicknessPreset(4f, 1)
    }

    private fun setupPalette() {
        val density = resources.displayMetrics.density
        val sizePx = (26 * density).toInt()
        val marginPx = (5 * density).toInt()

        paletteColors.forEachIndexed { idx, color ->
            val circle = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx).apply {
                    setMargins(marginPx, 0, marginPx, 0)
                }
                setOnClickListener { selectColor(idx) }
            }
            colorViews.add(circle)
            binding.llPalette.addView(circle)
        }
        selectColor(0)
    }

    private fun selectColor(index: Int) {
        selectedColorIndex = index
        binding.blackboardView.activeColor = paletteColors[index]
        val density = resources.displayMetrics.density
        colorViews.forEachIndexed { i, view ->
            val drawable = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(paletteColors[i])
                val strokeW = if (i == index) (2.5f * density).toInt() else (1f * density).toInt()
                val strokeColor = if (i == index) Color.parseColor("#1E5EFF") else Color.GRAY
                setStroke(strokeW, strokeColor)
            }
            view.background = drawable
        }
        if (binding.blackboardView.activeTool == DrawTool.STROKE_ERASER ||
            binding.blackboardView.activeTool == DrawTool.PIXEL_ERASER
        ) {
            selectTool(DrawTool.PEN)
        }
    }

    private fun selectTool(tool: DrawTool) {
        binding.blackboardView.activeTool = tool
        binding.btnToolEraser.setText(
            if (eraserIsStroke) R.string.tool_eraser_stroke else R.string.tool_eraser_pixel
        )
        styleChip(binding.btnToolPen, tool == DrawTool.PEN)
        styleChip(binding.btnToolHighlighter, tool == DrawTool.HIGHLIGHTER)
        styleChip(binding.btnToolLine, tool == DrawTool.LINE)
        styleChip(
            binding.btnToolEraser,
            tool == DrawTool.STROKE_ERASER || tool == DrawTool.PIXEL_ERASER
        )
    }

    private fun setThicknessPreset(widthDp: Float, presetIndex: Int) {
        binding.blackboardView.activeWidthDp = widthDp
        binding.seekThickness.progress = (widthDp.toInt() - 1).coerceIn(0, 15)
        updateThicknessPresetHighlight(presetIndex)
    }

    private fun updateThicknessPresetHighlight(activeIdx: Int) {
        styleChip(binding.btnSizeFine, activeIdx == 0)
        styleChip(binding.btnSizeMed, activeIdx == 1)
        styleChip(binding.btnSizeThick, activeIdx == 2)
    }

    private fun styleChip(button: AppCompatButton, active: Boolean) {
        button.setBackgroundResource(
            if (active) R.drawable.bg_tag_chip_selected else R.drawable.bg_tag_chip
        )
        if (active) {
            button.setTextColor(ContextCompat.getColor(this, android.R.color.white))
        } else {
            val tv = TypedValue()
            theme.resolveAttribute(R.attr.slateTextPrimary, tv, true)
            button.setTextColor(tv.data)
        }
    }

    private fun showBoardStyleDialog() {
        val options = arrayOf(
            "Bg: Classic Chalkboard",
            "Bg: Dark Slate",
            "Bg: AMOLED Black",
            "Bg: Whiteboard",
            "Guide: Blank",
            "Guide: Ruled Lines",
            "Guide: Math Grid",
            "Guide: Dot Grid"
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.board_style_title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> binding.blackboardView.bgStyle = BoardBgStyle.BLACKBOARD
                    1 -> binding.blackboardView.bgStyle = BoardBgStyle.SLATE
                    2 -> binding.blackboardView.bgStyle = BoardBgStyle.AMOLED
                    3 -> {
                        binding.blackboardView.bgStyle = BoardBgStyle.WHITEBOARD
                        if (selectedColorIndex == 0) selectColor(7)
                    }
                    4 -> binding.blackboardView.gridStyle = BoardGridStyle.NONE
                    5 -> binding.blackboardView.gridStyle = BoardGridStyle.LINES
                    6 -> binding.blackboardView.gridStyle = BoardGridStyle.GRID
                    7 -> binding.blackboardView.gridStyle = BoardGridStyle.DOTS
                }
            }
            .show()
    }

    private fun updateUndoRedoButtons() {
        val canUndo = binding.blackboardView.canUndo
        val canRedo = binding.blackboardView.canRedo
        binding.btnUndo.isEnabled = canUndo
        binding.btnUndo.alpha = if (canUndo) 1f else 0.35f
        binding.btnRedo.isEnabled = canRedo
        binding.btnRedo.alpha = if (canRedo) 1f else 0.35f
    }

    private fun scheduleAutoSave() {
        binding.tvSaveStatus.setText(R.string.status_saving)
        autoSaveJob?.cancel()
        autoSaveJob = lifecycleScope.launch {
            delay(AUTO_SAVE_DEBOUNCE_MS)
            persistDrawingNow()
            binding.tvSaveStatus.setText(R.string.status_saved)
        }
    }

    private fun flushSaveAsync() {
        if (!isInitialized) return
        autoSaveJob?.cancel()
        val id = noteId
        if (id <= 0L) return
        val strokes = binding.blackboardView.getCurrentStrokes()
        val bg = binding.blackboardView.bgStyle
        val grid = binding.blackboardView.gridStyle
        val isEmptyDefault = strokes.isEmpty() && bg == BoardBgStyle.BLACKBOARD && grid == BoardGridStyle.NONE

        val snapshot = if (!isEmptyDefault && binding.blackboardView.width > 0 && binding.blackboardView.height > 0) {
            binding.blackboardView.renderSnapshotBitmap()
        } else {
            null
        }

        persistScope.launch {
            withContext(NonCancellable) {
                persistSnapshot(id, bg, grid, strokes, isEmptyDefault, snapshot)
            }
        }
    }

    private suspend fun persistDrawingNow() {
        val id = noteId
        if (id <= 0L) return
        val strokes = binding.blackboardView.getCurrentStrokes()
        val bg = binding.blackboardView.bgStyle
        val grid = binding.blackboardView.gridStyle
        val isEmptyDefault = strokes.isEmpty() && bg == BoardBgStyle.BLACKBOARD && grid == BoardGridStyle.NONE

        val snapshot = if (!isEmptyDefault && binding.blackboardView.width > 0 && binding.blackboardView.height > 0) {
            binding.blackboardView.renderSnapshotBitmap()
        } else {
            null
        }

        withContext(Dispatchers.IO + NonCancellable) {
            persistSnapshot(id, bg, grid, strokes, isEmptyDefault, snapshot)
        }
    }

    private suspend fun persistSnapshot(
        id: Long,
        bg: BoardBgStyle,
        grid: BoardGridStyle,
        strokes: List<com.slatenote.app.drawing.DrawStroke>,
        isEmptyDefault: Boolean,
        snapshot: Bitmap?
    ) {
        saveMutex.withLock {
            try {
                if (isEmptyDefault) {
                    app.repository.deleteDrawing(id)
                } else {
                    app.repository.saveDrawing(id, bg, grid, strokes)
                    if (snapshot != null) {
                        sketchStore.savePreviewBitmap(id, snapshot)
                    }
                }
            } finally {
                snapshot?.recycle()
            }
        }
    }

    private fun finishNoAnim() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_NOTE_ID = "extra_note_id"
        private const val AUTO_SAVE_DEBOUNCE_MS = 500L
    }
}
