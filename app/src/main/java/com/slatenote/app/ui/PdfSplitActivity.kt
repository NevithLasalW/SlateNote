package com.slatenote.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.slatenote.app.R
import com.slatenote.app.SlateNoteApp
import com.slatenote.app.databinding.ActivityPdfSplitBinding
import com.slatenote.app.pdf.PageRangeParseResult
import com.slatenote.app.pdf.PdfDocumentHandle
import com.slatenote.app.pdf.PdfManipulationEngine
import com.slatenote.app.pdf.PdfPageRangeParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class PdfSplitActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfSplitBinding
    private lateinit var adapter: PdfThumbAdapter

    private var srcUri: Uri? = null
    private var docHandle: PdfDocumentHandle? = null
    private val selectedPages = linkedSetOf<Int>()
    private var exportJob: Job? = null

    private val pickPdfLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) openPdf(uri)
    }

    private val createSplitPdfLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        if (destUri != null) {
            runSplitExport(destUri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this, (application as SlateNoteApp).preferences.themeMode)
        super.onCreate(savedInstanceState)
        binding = ActivityPdfSplitBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = PdfThumbAdapter(lifecycleScope) { pageIndex ->
            if (pageIndex in selectedPages) {
                selectedPages.remove(pageIndex)
            } else {
                selectedPages.add(pageIndex)
            }
            adapter.updateSelection(selectedPages)
            binding.etPageRange.setText(selectedPages.sorted().joinToString(", ") { "${it + 1}" })
        }

        binding.rvThumbs.layoutManager = GridLayoutManager(this, 3)
        binding.rvThumbs.itemAnimator = null
        binding.rvThumbs.adapter = adapter

        binding.btnBack.setOnClickListener { finishNoAnim() }
        binding.btnPickPdf.setOnClickListener {
            pickPdfLauncher.launch(arrayOf("application/pdf"))
        }
        binding.btnExportSplit.setOnClickListener {
            val handle = docHandle
            if (handle == null) {
                Toast.makeText(this, R.string.split_no_file, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val pages = resolveTargetPages(handle.pageCount) ?: return@setOnClickListener
            selectedPages.clear()
            selectedPages.addAll(pages)
            createSplitPdfLauncher.launch("split_${System.currentTimeMillis()}.pdf")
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
        docHandle?.close()
        docHandle = null
    }

    private fun openPdf(uri: Uri) {
        lifecycleScope.launch {
            try {
                docHandle?.close()
                val handle = PdfDocumentHandle.open(this@PdfSplitActivity, uri)
                docHandle = handle
                srcUri = uri
                selectedPages.clear()
                for (i in 0 until handle.pageCount) {
                    selectedPages.add(i)
                }
                val (name, _) = PdfDocumentHandle.queryFileNameAndSize(contentResolver, uri)
                binding.tvFileInfo.text = "$name (${handle.pageCount} pages)"
                binding.etPageRange.setText("")
                adapter.setDocument(handle, selectedPages)
            } catch (e: Exception) {
                Toast.makeText(
                    this@PdfSplitActivity,
                    getString(R.string.export_note_error, e.message ?: "Unknown"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun resolveTargetPages(totalPages: Int): List<Int>? {
        val rawRange = binding.etPageRange.text?.toString().orEmpty().trim()
        if (rawRange.isEmpty()) {
            val list = selectedPages.sorted()
            if (list.isEmpty()) {
                Toast.makeText(this, "Select at least one page", Toast.LENGTH_SHORT).show()
                return null
            }
            return list
        }
        return when (val parsed = PdfPageRangeParser.parse(rawRange, totalPages)) {
            is PageRangeParseResult.Success -> parsed.zeroBasedPages
            is PageRangeParseResult.Error -> {
                Toast.makeText(this, parsed.message, Toast.LENGTH_LONG).show()
                null
            }
        }
    }

    private fun runSplitExport(destUri: Uri) {
        val source = srcUri ?: return
        val pages = selectedPages.sorted()
        val progressDialog = AlertDialog.Builder(this)
            .setTitle(R.string.tool_split_title)
            .setMessage(getString(R.string.img_pdf_progress_format, 1, pages.size))
            .setCancelable(false)
            .setNegativeButton(R.string.dialog_cancel) { _, _ -> exportJob?.cancel() }
            .show()

        exportJob = lifecycleScope.launch {
            try {
                PdfManipulationEngine.splitPdf(
                    context = this@PdfSplitActivity,
                    srcUri = source,
                    zeroBasedPages = pages,
                    destUri = destUri,
                    onProgress = { cur, tot ->
                        progressDialog.setMessage(getString(R.string.img_pdf_progress_format, cur, tot))
                    }
                )
                progressDialog.dismiss()
                Toast.makeText(this@PdfSplitActivity, R.string.pdf_saved_toast, Toast.LENGTH_SHORT).show()
                val viewIntent = Intent(this@PdfSplitActivity, PdfViewerActivity::class.java).apply {
                    data = destUri
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(viewIntent)
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            } catch (_: CancellationException) {
                progressDialog.dismiss()
            } catch (e: Exception) {
                progressDialog.dismiss()
                Toast.makeText(
                    this@PdfSplitActivity,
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
