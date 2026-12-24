package com.slatenote.app.ui

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.slatenote.app.R
import com.slatenote.app.SlateNoteApp
import com.slatenote.app.databinding.ActivityPdfToImagesBinding
import com.slatenote.app.pdf.PageRangeParseResult
import com.slatenote.app.pdf.PdfDocumentHandle
import com.slatenote.app.pdf.PdfImageExportFormat
import com.slatenote.app.pdf.PdfManipulationEngine
import com.slatenote.app.pdf.PdfPageRangeParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PdfToImagesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfToImagesBinding
    private var srcUri: Uri? = null
    private var totalPages: Int = 0
    private var pendingPages: List<Int> = emptyList()
    private var exportJob: Job? = null

    private val pickPdfLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                try {
                    val (name, _) = PdfDocumentHandle.queryFileNameAndSize(contentResolver, uri)
                    val count = PdfDocumentHandle.open(this@PdfToImagesActivity, uri).use { it.pageCount }
                    srcUri = uri
                    totalPages = count
                    binding.tvFileInfo.text = "$name ($count pages)"
                } catch (e: Exception) {
                    Toast.makeText(
                        this@PdfToImagesActivity,
                        getString(R.string.export_note_error, e.message ?: "Unknown"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private val pickFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runExport(treeUri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this, (application as SlateNoteApp).preferences.themeMode)
        super.onCreate(savedInstanceState)
        binding = ActivityPdfToImagesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finishNoAnim() }
        binding.btnPickPdf.setOnClickListener {
            pickPdfLauncher.launch(arrayOf("application/pdf"))
        }
        binding.btnExportImages.setOnClickListener {
            if (srcUri == null || totalPages <= 0) {
                Toast.makeText(this, R.string.split_no_file, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val raw = binding.etPageRange.text?.toString().orEmpty()
            when (val parsed = PdfPageRangeParser.parse(raw, totalPages)) {
                is PageRangeParseResult.Success -> {
                    pendingPages = parsed.zeroBasedPages
                    pickFolderLauncher.launch(null)
                }
                is PageRangeParseResult.Error -> {
                    Toast.makeText(this, parsed.message, Toast.LENGTH_LONG).show()
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishNoAnim()
            }
        })
    }

    override fun onDestroy() {
        super.onDestroy()
        exportJob?.cancel()
    }

    private fun runExport(treeUri: Uri) {
        val source = srcUri ?: return
        val pages = pendingPages
        val format = if (binding.rbPng.isChecked) {
            PdfImageExportFormat.PNG
        } else {
            PdfImageExportFormat.JPEG
        }

        val progressDialog = AlertDialog.Builder(this)
            .setTitle(R.string.tool_pdf_to_images_title)
            .setMessage(getString(R.string.img_pdf_progress_format, 1, pages.size))
            .setCancelable(false)
            .setNegativeButton(R.string.dialog_cancel) { _, _ -> exportJob?.cancel() }
            .show()

        exportJob = lifecycleScope.launch {
            try {
                val count = PdfManipulationEngine.exportPdfToImages(
                    context = this@PdfToImagesActivity,
                    srcUri = source,
                    treeUri = treeUri,
                    zeroBasedPages = pages,
                    format = format,
                    onProgress = { cur, tot ->
                        withContext(Dispatchers.Main) {
                            progressDialog.setMessage(getString(R.string.img_pdf_progress_format, cur, tot))
                        }
                    }
                )
                progressDialog.dismiss()
                Toast.makeText(
                    this@PdfToImagesActivity,
                    getString(R.string.pdf_to_img_success, count),
                    Toast.LENGTH_SHORT
                ).show()
            } catch (_: CancellationException) {
                progressDialog.dismiss()
            } catch (e: Exception) {
                progressDialog.dismiss()
                Toast.makeText(
                    this@PdfToImagesActivity,
                    getString(R.string.export_note_error, e.message ?: "Unknown"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun finishNoAnim() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
