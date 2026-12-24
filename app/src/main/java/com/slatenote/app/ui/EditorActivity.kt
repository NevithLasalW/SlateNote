package com.slatenote.app.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.slatenote.app.R
import com.slatenote.app.SlateNoteApp
import com.slatenote.app.data.BackupManager
import com.slatenote.app.data.LaunchFocus
import com.slatenote.app.data.NoteImage
import com.slatenote.app.data.NoteImageStore
import com.slatenote.app.databinding.ActivityEditorBinding
import com.slatenote.app.drawing.SketchFileStore
import com.slatenote.app.editor.ChecklistHelper
import com.slatenote.app.pdf.NotePdfExporter
import com.slatenote.app.pdf.PdfFontSize
import com.slatenote.app.pdf.PdfLayoutMath
import com.slatenote.app.pdf.PdfPageSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class EditorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEditorBinding

    private val viewModel: EditorViewModel by viewModels {
        EditorViewModel.Factory((application as SlateNoteApp).repository)
    }

    private var suppressWatchers = false
    private var initialPopulated = false
    private var pendingPdfPageSize = PdfPageSize.A4
    private var pendingPdfFontSize = PdfFontSize.MEDIUM
    private var sketchPreviewBitmap: Bitmap? = null
    private val sketchStore by lazy { SketchFileStore(this) }
    private val imageStore by lazy { NoteImageStore(this) }
    private val attachedThumbBitmaps = mutableListOf<Bitmap>()
    private var attachedImages: List<NoteImage> = emptyList()

    private val pickNoteImagesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            importSelectedImages(uris)
        }
    }

    private val exportPdfLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        if (destUri != null) exportCurrentNoteAsPdf(destUri)
    }

    private val exportMdLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { destUri ->
        if (destUri != null) exportCurrentNote(destUri, asMarkdown = true)
    }

    private val exportTxtLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { destUri ->
        if (destUri != null) exportCurrentNote(destUri, asMarkdown = false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = (application as SlateNoteApp).preferences
        ThemeHelper.applyTheme(this, prefs.themeMode)
        super.onCreate(savedInstanceState)
        binding = ActivityEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.etBody.textSize = prefs.editorFontSize.bodySp
        val bodyTypeface = if (prefs.useMonospace) Typeface.MONOSPACE else Typeface.DEFAULT
        binding.etBody.typeface = bodyTypeface

        val noteId = intent.getLongExtra(EXTRA_NOTE_ID, -1L)
        val isSendIntent = intent.action == Intent.ACTION_SEND && intent.type == "text/plain"
        val sharedTitle = if (isSendIntent) intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty() else ""
        val sharedBody = if (isSendIntent) intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty() else ""

        viewModel.load(noteId = noteId, sharedTitle = sharedTitle, sharedBody = sharedBody)

        setupToolbar()
        setupTextWatchers()
        setupBackNavigation()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    renderState(state, isNewNote = noteId <= 0L && !isSendIntent)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshSketchPreview()
        refreshNoteImages()
    }

    override fun onPause() {
        super.onPause()
        val hasSketch = binding.sketchPreviewCard.visibility == View.VISIBLE
        val hasImages = attachedImages.isNotEmpty()
        viewModel.flushSaveAsync(discardIfBlank = isFinishing && !hasSketch && !hasImages)
    }

    override fun onDestroy() {
        super.onDestroy()
        binding.ivSketchPreview.setImageDrawable(null)
        sketchPreviewBitmap?.recycle()
        sketchPreviewBitmap = null
        clearNoteImageViews()
    }

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener { finishNoAnim() }

        binding.btnUndo.setOnClickListener {
            val snap = viewModel.undo() ?: return@setOnClickListener
            applyEditorTexts(snap.title, snap.body, snap.tags, snap.bodyCursor)
        }

        binding.btnRedo.setOnClickListener {
            val snap = viewModel.redo() ?: return@setOnClickListener
            applyEditorTexts(snap.title, snap.body, snap.tags, snap.bodyCursor)
        }

        binding.btnChecklist.setOnClickListener {
            val body = binding.etBody.text?.toString().orEmpty()
            val cursor = binding.etBody.selectionStart.coerceAtLeast(0)
            val result = ChecklistHelper.toggleChecklistLine(body, cursor)
            applyBodyChange(result.text, result.cursorPos, forceUndoBoundary = true)
        }

        binding.btnDraw.setOnClickListener {
            openBlackboardForNote()
        }

        binding.btnAttachImage.setOnClickListener {
            pickNoteImagesLauncher.launch(arrayOf("image/*"))
        }

        binding.sketchPreviewCard.setOnClickListener {
            openBlackboardForNote()
        }

        binding.btnDeleteSketch.setOnClickListener {
            val id = viewModel.uiState.value.noteId
            if (id > 0L) {
                lifecycleScope.launch {
                    (application as SlateNoteApp).repository.deleteDrawing(id)
                    clearSketchPreviewView()
                }
            }
        }

        binding.btnPin.setOnClickListener {
            viewModel.togglePin()
        }

        binding.btnShare.setOnClickListener {
            shareNote()
        }

        binding.btnOverflow.setOnClickListener { anchor ->
            showOverflowMenu(anchor)
        }
    }

    private fun setupTextWatchers() {
        val simpleWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppressWatchers) return
                notifyContentChanged(forceUndoBoundary = false)
            }
        }
        binding.etTitle.addTextChangedListener(simpleWatcher)
        binding.etTags.addTextChangedListener(simpleWatcher)

        binding.etBody.addTextChangedListener(object : TextWatcher {
            private var insertedNewlineAt = -1

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                insertedNewlineAt = if (!suppressWatchers && before == 0 && count == 1 &&
                    s != null && start in s.indices && s[start] == '\n'
                ) {
                    start
                } else {
                    -1
                }
            }

            override fun afterTextChanged(s: Editable?) {
                if (suppressWatchers) return
                val newlineIdx = insertedNewlineAt
                insertedNewlineAt = -1

                if (newlineIdx >= 0 && s != null) {
                    val result = ChecklistHelper.handleNewlineInserted(s.toString(), newlineIdx)
                    if (result != null) {
                        applyBodyChange(result.text, result.cursorPos, forceUndoBoundary = true)
                        return
                    }
                }
                notifyContentChanged(forceUndoBoundary = false)
            }
        })
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishNoAnim()
            }
        })
    }

    private fun renderState(state: EditorUiState, isNewNote: Boolean) {
        if (state.isLoaded && !initialPopulated) {
            initialPopulated = true
            applyEditorTexts(state.title, state.body, state.tags, state.body.length)
            if (isNewNote && state.title.isEmpty() && state.body.isEmpty()) {
                focusAndShowKeyboard()
            }
        }

        binding.btnUndo.isEnabled = state.canUndo
        binding.btnUndo.alpha = if (state.canUndo) 1f else 0.35f

        binding.btnRedo.isEnabled = state.canRedo
        binding.btnRedo.alpha = if (state.canRedo) 1f else 0.35f

        binding.btnPin.alpha = if (state.isPinned) 1f else 0.45f

        val statusLabel = when (state.saveStatus) {
            SaveStatus.SAVED -> getString(R.string.status_saved)
            SaveStatus.SAVING -> getString(R.string.status_saving)
            SaveStatus.UNSAVED -> getString(R.string.status_unsaved)
        }
        binding.tvStatus.text = getString(
            R.string.status_format,
            state.wordCount,
            state.charCount,
            statusLabel
        )
    }

    private fun focusAndShowKeyboard() {
        val focusTarget = if ((application as SlateNoteApp).preferences.launchFocus == LaunchFocus.TITLE) {
            binding.etTitle
        } else {
            binding.etBody
        }
        focusTarget.requestFocus()
        focusTarget.post {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(focusTarget, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun applyEditorTexts(title: String, body: String, tags: String, bodyCursor: Int) {
        suppressWatchers = true
        binding.etTitle.setText(title)
        binding.etTitle.setSelection(title.length)
        binding.etTags.setText(tags)
        binding.etTags.setSelection(tags.length)
        binding.etBody.setText(body)
        binding.etBody.setSelection(bodyCursor.coerceIn(0, body.length))
        suppressWatchers = false
    }

    private fun applyBodyChange(newBody: String, newCursor: Int, forceUndoBoundary: Boolean) {
        suppressWatchers = true
        binding.etBody.setText(newBody)
        binding.etBody.setSelection(newCursor.coerceIn(0, newBody.length))
        suppressWatchers = false
        notifyContentChanged(forceUndoBoundary = forceUndoBoundary)
    }

    private fun notifyContentChanged(forceUndoBoundary: Boolean) {
        viewModel.onContentChanged(
            title = binding.etTitle.text?.toString().orEmpty(),
            body = binding.etBody.text?.toString().orEmpty(),
            tags = binding.etTags.text?.toString().orEmpty(),
            bodyCursor = binding.etBody.selectionStart.coerceAtLeast(0),
            forceUndoBoundary = forceUndoBoundary
        )
    }

    private fun showOverflowMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, MENU_TOGGLE_CHECK, 0, R.string.editor_menu_toggle_check)
        popup.menu.add(0, MENU_EXPORT_PDF, 1, R.string.editor_menu_export_pdf)
        popup.menu.add(0, MENU_EXPORT_MD, 2, R.string.editor_menu_export_md)
        popup.menu.add(0, MENU_EXPORT_TXT, 3, R.string.editor_menu_export_txt)
        popup.menu.add(0, MENU_ARCHIVE, 4, R.string.editor_menu_archive)
        popup.menu.add(0, MENU_TRASH, 5, R.string.editor_menu_trash)

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_TOGGLE_CHECK -> {
                    val body = binding.etBody.text?.toString().orEmpty()
                    val cursor = binding.etBody.selectionStart.coerceAtLeast(0)
                    val result = ChecklistHelper.toggleCheckState(body, cursor)
                    applyBodyChange(result.text, result.cursorPos, forceUndoBoundary = true)
                }
                MENU_EXPORT_PDF -> showPdfOptionsDialog()
                MENU_EXPORT_MD -> exportMdLauncher.launch("${safeFileName()}.md")
                MENU_EXPORT_TXT -> exportTxtLauncher.launch("${safeFileName()}.txt")
                MENU_ARCHIVE -> lifecycleScope.launch {
                    viewModel.archiveAndClose()
                    finishNoAnim()
                }
                MENU_TRASH -> lifecycleScope.launch {
                    viewModel.trashAndClose()
                    finishNoAnim()
                }
            }
            true
        }
        popup.show()
    }

    private fun showPdfOptionsDialog() {
        val options = arrayOf(
            "A4 · Small Font",
            "A4 · Medium Font",
            "A4 · Large Font",
            "Letter · Small Font",
            "Letter · Medium Font",
            "Letter · Large Font"
        )
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.pdf_options_title)
            .setItems(options) { _, which ->
                pendingPdfPageSize = if (which < 3) PdfPageSize.A4 else PdfPageSize.LETTER
                pendingPdfFontSize = when (which % 3) {
                    0 -> PdfFontSize.SMALL
                    2 -> PdfFontSize.LARGE
                    else -> PdfFontSize.MEDIUM
                }
                exportPdfLauncher.launch("${safeFileName()}.pdf")
            }
            .show()
    }

    private fun importSelectedImages(uris: List<android.net.Uri>) {
        val title = binding.etTitle.text?.toString().orEmpty()
        val body = binding.etBody.text?.toString().orEmpty()
        val tags = binding.etTags.text?.toString().orEmpty()
        lifecycleScope.launch {
            try {
                val id = viewModel.ensureNoteIdForDrawing(title, body, tags)
                val repo = (application as SlateNoteApp).repository
                for (uri in uris) {
                    val file = imageStore.importImage(contentResolver, id, uri)
                    repo.addNoteImage(id, file.absolutePath)
                }
                refreshNoteImages()
            } catch (e: Exception) {
                Toast.makeText(
                    this@EditorActivity,
                    getString(R.string.export_note_error, e.message ?: "Unknown"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun refreshNoteImages() {
        val id = viewModel.uiState.value.noteId
        if (id <= 0L) {
            clearNoteImageViews()
            binding.hsvNoteImages.visibility = View.GONE
            return
        }
        lifecycleScope.launch {
            val repo = (application as SlateNoteApp).repository
            val images = repo.getNoteImages(id)
            attachedImages = images
            if (images.isEmpty()) {
                clearNoteImageViews()
                binding.hsvNoteImages.visibility = View.GONE
                return@launch
            }

            val thumbs = withContext(Dispatchers.IO) {
                images.mapNotNull { img ->
                    decodeSampledFile(img.filePath, 200)?.let { bmp -> img to bmp }
                }
            }
            clearNoteImageViews()
            if (thumbs.isEmpty()) {
                binding.hsvNoteImages.visibility = View.GONE
                return@launch
            }

            binding.hsvNoteImages.visibility = View.VISIBLE
            val density = resources.displayMetrics.density
            val sizePx = (78 * density).toInt()
            val marginEndPx = (8 * density).toInt()

            thumbs.forEach { (noteImg, bmp) ->
                attachedThumbBitmaps.add(bmp)
                val iv = ImageView(this@EditorActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(sizePx, sizePx).apply {
                        setMargins(0, 0, marginEndPx, 0)
                    }
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setBackgroundResource(R.drawable.bg_note_row)
                    setPadding(2, 2, 2, 2)
                    setImageBitmap(bmp)
                    setOnClickListener { showAttachedImageDialog(noteImg) }
                }
                binding.llNoteImages.addView(iv)
            }
        }
    }

    private fun showAttachedImageDialog(noteImg: NoteImage) {
        val previewView = ImageView(this).apply {
            adjustViewBounds = true
            setPadding(24, 24, 24, 24)
        }
        var previewBmp: Bitmap? = null
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                decodeSampledFile(noteImg.filePath, 1000)
            }
            if (bmp != null) {
                previewBmp = bmp
                previewView.setImageBitmap(bmp)
            }
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.note_image_preview_title)
            .setView(previewView)
            .setPositiveButton(R.string.img_pdf_remove) { _, _ ->
                lifecycleScope.launch {
                    (application as SlateNoteApp).repository.deleteNoteImage(noteImg.id, noteImg.filePath)
                    refreshNoteImages()
                }
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .setOnDismissListener {
                previewView.setImageDrawable(null)
                previewBmp?.recycle()
                previewBmp = null
            }
            .show()
    }

    private fun decodeSampledFile(path: String, maxEdgePx: Int): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = PdfLayoutMath.calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun clearNoteImageViews() {
        binding.llNoteImages.removeAllViews()
        attachedThumbBitmaps.forEach { it.recycle() }
        attachedThumbBitmaps.clear()
    }

    private fun openBlackboardForNote() {
        val title = binding.etTitle.text?.toString().orEmpty()
        val body = binding.etBody.text?.toString().orEmpty()
        val tags = binding.etTags.text?.toString().orEmpty()
        lifecycleScope.launch {
            val id = viewModel.ensureNoteIdForDrawing(title, body, tags)
            val intent = Intent(this@EditorActivity, BlackboardActivity::class.java).apply {
                putExtra(BlackboardActivity.EXTRA_NOTE_ID, id)
            }
            startActivity(intent)
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun refreshSketchPreview() {
        val id = viewModel.uiState.value.noteId
        if (id <= 0L) {
            clearSketchPreviewView()
            return
        }
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                val file = sketchStore.fileForNote(id)
                if (!file.exists()) return@withContext null
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeFile(file.absolutePath, opts)
            }
            if (bmp != null) {
                val prev = sketchPreviewBitmap
                sketchPreviewBitmap = bmp
                binding.ivSketchPreview.setImageBitmap(bmp)
                binding.sketchPreviewCard.visibility = View.VISIBLE
                prev?.recycle()
            } else {
                clearSketchPreviewView()
            }
        }
    }

    private fun clearSketchPreviewView() {
        binding.sketchPreviewCard.visibility = View.GONE
        binding.ivSketchPreview.setImageDrawable(null)
        sketchPreviewBitmap?.recycle()
        sketchPreviewBitmap = null
    }

    private fun exportCurrentNoteAsPdf(destUri: android.net.Uri) {
        val title = binding.etTitle.text?.toString().orEmpty()
        val body = binding.etBody.text?.toString().orEmpty()
        val tags = binding.etTags.text?.toString().orEmpty()
        val noteId = viewModel.uiState.value.noteId
        val sketchFile = if (noteId > 0L) sketchStore.fileForNote(noteId).takeIf { it.exists() } else null
        val imageFiles = attachedImages.map { File(it.filePath) }.filter { it.exists() }
        lifecycleScope.launch {
            try {
                NotePdfExporter.exportNoteToPdf(
                    resolver = contentResolver,
                    destUri = destUri,
                    title = title,
                    body = body,
                    tags = tags,
                    updatedAtMs = System.currentTimeMillis(),
                    pageSize = pendingPdfPageSize,
                    fontSize = pendingPdfFontSize,
                    sketchFile = sketchFile,
                    imageFiles = imageFiles
                )
                Toast.makeText(this@EditorActivity, R.string.export_note_success, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(
                    this@EditorActivity,
                    getString(R.string.export_note_error, e.message ?: "Unknown"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun safeFileName(): String {
        val raw = binding.etTitle.text?.toString().orEmpty().trim()
        return raw.ifEmpty { "note" }
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .take(40)
    }

    private fun exportCurrentNote(destUri: android.net.Uri, asMarkdown: Boolean) {
        val title = binding.etTitle.text?.toString().orEmpty()
        val body = binding.etBody.text?.toString().orEmpty()
        val tags = binding.etTags.text?.toString().orEmpty()
        lifecycleScope.launch {
            try {
                BackupManager.exportSingleNote(
                    resolver = contentResolver,
                    destUri = destUri,
                    title = title,
                    body = body,
                    tags = tags,
                    asMarkdown = asMarkdown
                )
                Toast.makeText(this@EditorActivity, R.string.export_note_success, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(
                    this@EditorActivity,
                    getString(R.string.export_note_error, e.message ?: "Unknown"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun shareNote() {
        val title = binding.etTitle.text?.toString().orEmpty().trim()
        val body = binding.etBody.text?.toString().orEmpty().trim()
        val shareBody = if (title.isNotEmpty() && body.isNotEmpty()) {
            "$title\n\n$body"
        } else {
            title.ifEmpty { body }
        }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, shareBody)
        }
        startActivity(Intent.createChooser(sendIntent, getString(R.string.share_chooser_title)))
    }

    private fun finishNoAnim() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_NOTE_ID = "extra_note_id"
        private const val MENU_TOGGLE_CHECK = 1
        private const val MENU_EXPORT_PDF = 2
        private const val MENU_EXPORT_MD = 3
        private const val MENU_EXPORT_TXT = 4
        private const val MENU_ARCHIVE = 5
        private const val MENU_TRASH = 6
    }
}
