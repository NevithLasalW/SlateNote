package com.slatenote.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.slatenote.app.R
import com.slatenote.app.SlateNoteApp
import com.slatenote.app.databinding.ActivityImageToPdfBinding
import com.slatenote.app.pdf.ImageColorFilter
import com.slatenote.app.pdf.ImageDecoderUtil
import com.slatenote.app.pdf.ImagePdfExporter
import com.slatenote.app.pdf.ImagePdfQuality
import com.slatenote.app.pdf.PdfImageItem
import com.slatenote.app.pdf.PdfMargin
import com.slatenote.app.pdf.PdfOrientation
import com.slatenote.app.pdf.PdfPageSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ImageToPdfActivity : AppCompatActivity() {

    private lateinit var binding: ActivityImageToPdfBinding
    private lateinit var adapter: PdfImageAdapter

    private val imageList = mutableListOf<PdfImageItem>()
    private var pageSize = PdfPageSize.A4
    private var orientation = PdfOrientation.AUTO
    private var margin = PdfMargin.SMALL
    private var quality = ImagePdfQuality.BALANCED
    private var colorFilter = ImageColorFilter.ORIGINAL

    private var pendingCameraFilePath: String? = null
    private var pendingCameraUri: Uri? = null
    private var exportJob: Job? = null

    private val pickImagesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {
                }
                imageList.add(PdfImageItem(uri))
            }
            refreshList()
        }
    }

    private val capturePhotoLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            imageList.add(PdfImageItem(uri))
            refreshList()
        } else {
            pendingCameraFilePath?.let { File(it).delete() }
        }
        pendingCameraFilePath = null
        pendingCameraUri = null
    }

    private val createPdfLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        if (destUri != null && imageList.isNotEmpty()) {
            startExport(destUri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this, (application as SlateNoteApp).preferences.themeMode)
        super.onCreate(savedInstanceState)
        binding = ActivityImageToPdfBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState != null) {
            pendingCameraFilePath = savedInstanceState.getString(STATE_CAMERA_FILE)
            val uriStr = savedInstanceState.getString(STATE_CAMERA_URI)
            pendingCameraUri = uriStr?.let { Uri.parse(it) }
        }

        setupRecyclerView()
        setupControls()
        updateOptionLabels()
        refreshList()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishNoAnim()
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_CAMERA_FILE, pendingCameraFilePath)
        outState.putString(STATE_CAMERA_URI, pendingCameraUri?.toString())
    }

    override fun onDestroy() {
        super.onDestroy()
        exportJob?.cancel()
        if (isFinishing) {
            cleanupCameraCache()
        }
    }

    private fun setupRecyclerView() {
        adapter = PdfImageAdapter(
            resolver = contentResolver,
            scope = lifecycleScope,
            onPreview = { pos -> showPagePreviewDialog(pos) },
            onRotate = { pos ->
                if (pos in imageList.indices) {
                    val cur = imageList[pos]
                    imageList[pos] = cur.copy(rotationDeg = (cur.rotationDeg + 90) % 360)
                    adapter.setItems(imageList, colorFilter)
                }
            },
            onFlip = { pos ->
                if (pos in imageList.indices) {
                    val cur = imageList[pos]
                    imageList[pos] = cur.copy(flipHorizontal = !cur.flipHorizontal)
                    adapter.setItems(imageList, colorFilter)
                }
            },
            onRemove = { pos ->
                if (pos in imageList.indices) {
                    imageList.removeAt(pos)
                    refreshList()
                }
            }
        )

        binding.rvImages.layoutManager = LinearLayoutManager(this)
        binding.rvImages.itemAnimator = null
        binding.rvImages.adapter = adapter

        val touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0
        ) {
            override fun onMove(
                rv: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = viewHolder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from in imageList.indices && to in imageList.indices) {
                    val moved = imageList.removeAt(from)
                    imageList.add(to, moved)
                    adapter.moveItem(from, to)
                    return true
                }
                return false
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

            override fun clearView(rv: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(rv, viewHolder)
                adapter.setItems(imageList, colorFilter)
            }
        })
        touchHelper.attachToRecyclerView(binding.rvImages)
    }

    private fun setupControls() {
        binding.btnBack.setOnClickListener { finishNoAnim() }
        binding.btnAddImages.setOnClickListener {
            pickImagesLauncher.launch(arrayOf("image/*"))
        }
        binding.btnCapture.setOnClickListener {
            launchCameraCapture()
        }

        binding.btnOptPageSize.setOnClickListener {
            pageSize = when (pageSize) {
                PdfPageSize.A4 -> PdfPageSize.LETTER
                PdfPageSize.LETTER -> PdfPageSize.FIT_TO_IMAGE
                PdfPageSize.FIT_TO_IMAGE -> PdfPageSize.A4
            }
            updateOptionLabels()
        }
        binding.btnOptOrient.setOnClickListener {
            orientation = when (orientation) {
                PdfOrientation.AUTO -> PdfOrientation.PORTRAIT
                PdfOrientation.PORTRAIT -> PdfOrientation.LANDSCAPE
                PdfOrientation.LANDSCAPE -> PdfOrientation.AUTO
            }
            updateOptionLabels()
        }
        binding.btnOptMargin.setOnClickListener {
            margin = when (margin) {
                PdfMargin.NONE -> PdfMargin.SMALL
                PdfMargin.SMALL -> PdfMargin.STANDARD
                PdfMargin.STANDARD -> PdfMargin.NONE
            }
            updateOptionLabels()
        }
        binding.btnOptQuality.setOnClickListener {
            quality = when (quality) {
                ImagePdfQuality.HIGH -> ImagePdfQuality.BALANCED
                ImagePdfQuality.BALANCED -> ImagePdfQuality.COMPACT
                ImagePdfQuality.COMPACT -> ImagePdfQuality.HIGH
            }
            updateOptionLabels()
        }
        binding.btnOptFilter.setOnClickListener {
            colorFilter = when (colorFilter) {
                ImageColorFilter.ORIGINAL -> ImageColorFilter.GRAYSCALE
                ImageColorFilter.GRAYSCALE -> ImageColorFilter.DOCUMENT_SCAN
                ImageColorFilter.DOCUMENT_SCAN -> ImageColorFilter.ORIGINAL
            }
            updateOptionLabels()
            adapter.setItems(imageList, colorFilter)
        }

        binding.btnExportPdf.setOnClickListener {
            if (imageList.isEmpty()) {
                Toast.makeText(this, R.string.img_pdf_empty, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            createPdfLauncher.launch("slatenote_images_${System.currentTimeMillis()}.pdf")
        }
    }

    private fun showPagePreviewDialog(pos: Int) {
        if (pos !in imageList.indices) return
        val item = imageList[pos]
        val previewView = ImageView(this).apply {
            adjustViewBounds = true
            setPadding(24, 24, 24, 24)
        }
        var previewBmp: android.graphics.Bitmap? = null
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                try {
                    ImageDecoderUtil.decodeForPdf(
                        resolver = contentResolver,
                        uri = item.uri,
                        extraRotationDeg = item.rotationDeg,
                        flipHorizontal = item.flipHorizontal,
                        quality = ImagePdfQuality.COMPACT,
                        colorFilter = colorFilter
                    )
                } catch (_: Exception) {
                    null
                }
            }
            if (bmp != null) {
                previewBmp = bmp
                previewView.setImageBitmap(bmp)
            }
        }

        AlertDialog.Builder(this)
            .setTitle("Page ${pos + 1} of ${imageList.size}")
            .setView(previewView)
            .setPositiveButton("Move Up") { _, _ ->
                if (pos > 0) {
                    val moved = imageList.removeAt(pos)
                    imageList.add(pos - 1, moved)
                    refreshList()
                }
            }
            .setNeutralButton("Move Down") { _, _ ->
                if (pos + 1 < imageList.size) {
                    val moved = imageList.removeAt(pos)
                    imageList.add(pos + 1, moved)
                    refreshList()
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

    private fun launchCameraCapture() {
        val dir = File(cacheDir, "camera_captures").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        pendingCameraFilePath = file.absolutePath
        pendingCameraUri = uri
        capturePhotoLauncher.launch(uri)
    }

    private fun startExport(destUri: Uri) {
        val progressDialog = AlertDialog.Builder(this)
            .setTitle(R.string.tool_image_to_pdf_title)
            .setMessage(getString(R.string.img_pdf_progress_format, 1, imageList.size))
            .setCancelable(false)
            .setNegativeButton(R.string.dialog_cancel) { _, _ ->
                exportJob?.cancel()
            }
            .show()

        val snapshotItems = imageList.toList()
        exportJob = lifecycleScope.launch {
            try {
                ImagePdfExporter.exportImagesToPdf(
                    resolver = contentResolver,
                    destUri = destUri,
                    items = snapshotItems,
                    pageSize = pageSize,
                    orientation = orientation,
                    margin = margin,
                    quality = quality,
                    colorFilter = colorFilter,
                    onProgress = { current, total ->
                        withContext(Dispatchers.Main) {
                            progressDialog.setMessage(
                                getString(R.string.img_pdf_progress_format, current, total)
                            )
                        }
                    }
                )
                progressDialog.dismiss()
                showPostExportDialog(destUri)
            } catch (_: CancellationException) {
                progressDialog.dismiss()
            } catch (e: Exception) {
                progressDialog.dismiss()
                Toast.makeText(
                    this@ImageToPdfActivity,
                    getString(R.string.export_note_error, e.message ?: "Unknown"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun showPostExportDialog(pdfUri: Uri) {
        AlertDialog.Builder(this)
            .setTitle(R.string.img_pdf_done_title)
            .setPositiveButton(R.string.img_pdf_open) { _, _ ->
                val openIntent = Intent(this, PdfViewerActivity::class.java).apply {
                    data = pdfUri
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(openIntent)
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
            .setNeutralButton(R.string.img_pdf_share) { _, _ ->
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, pdfUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(shareIntent, getString(R.string.img_pdf_share)))
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun updateOptionLabels() {
        binding.btnOptPageSize.text = when (pageSize) {
            PdfPageSize.A4 -> "Size: A4"
            PdfPageSize.LETTER -> "Size: Letter"
            PdfPageSize.FIT_TO_IMAGE -> "Size: Fit"
        }
        binding.btnOptOrient.text = when (orientation) {
            PdfOrientation.AUTO -> "Orient: Auto"
            PdfOrientation.PORTRAIT -> "Orient: Port"
            PdfOrientation.LANDSCAPE -> "Orient: Land"
        }
        binding.btnOptMargin.text = when (margin) {
            PdfMargin.NONE -> "Margin: None"
            PdfMargin.SMALL -> "Margin: 16pt"
            PdfMargin.STANDARD -> "Margin: 36pt"
        }
        binding.btnOptQuality.setText(
            when (quality) {
                ImagePdfQuality.HIGH -> R.string.img_pdf_qual_high
                ImagePdfQuality.BALANCED -> R.string.img_pdf_qual_bal
                ImagePdfQuality.COMPACT -> R.string.img_pdf_qual_comp
            }
        )
        binding.btnOptFilter.setText(
            when (colorFilter) {
                ImageColorFilter.ORIGINAL -> R.string.img_pdf_filter_orig
                ImageColorFilter.GRAYSCALE -> R.string.img_pdf_filter_gray
                ImageColorFilter.DOCUMENT_SCAN -> R.string.img_pdf_filter_scan
            }
        )
    }

    private fun refreshList() {
        adapter.setItems(imageList, colorFilter)
        binding.tvEmpty.visibility = if (imageList.isEmpty()) View.VISIBLE else View.GONE
        binding.btnExportPdf.isEnabled = imageList.isNotEmpty()
    }

    private fun cleanupCameraCache() {
        val dir = File(cacheDir, "camera_captures")
        if (dir.exists()) {
            dir.deleteRecursively()
        }
    }

    private fun finishNoAnim() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val STATE_CAMERA_FILE = "state_camera_file"
        private const val STATE_CAMERA_URI = "state_camera_uri"
    }
}
