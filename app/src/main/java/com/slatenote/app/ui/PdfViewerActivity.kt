package com.slatenote.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.slatenote.app.R
import com.slatenote.app.SlateNoteApp
import com.slatenote.app.databinding.ActivityPdfViewerBinding
import com.slatenote.app.pdf.PdfDocumentHandle
import kotlinx.coroutines.launch

class PdfViewerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfViewerBinding
    private lateinit var adapter: PdfViewerAdapter

    private var pdfHandle: PdfDocumentHandle? = null
    private var pdfUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this, (application as SlateNoteApp).preferences.themeMode)
        super.onCreate(savedInstanceState)
        binding = ActivityPdfViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = PdfViewerAdapter(lifecycleScope)
        val layoutManager = LinearLayoutManager(this)
        binding.rvPages.layoutManager = layoutManager
        binding.rvPages.itemAnimator = null
        binding.rvPages.adapter = adapter

        binding.rvPages.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val total = pdfHandle?.pageCount ?: return
                val firstVisible = layoutManager.findFirstVisibleItemPosition()
                if (firstVisible >= 0) {
                    updateIndicator(firstVisible + 1, total)
                }
            }
        })

        binding.btnBack.setOnClickListener { finishNoAnim() }
        binding.btnShare.setOnClickListener {
            val uri = pdfUri ?: return@setOnClickListener
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, getString(R.string.img_pdf_share)))
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishNoAnim()
            }
        })

        val uri = intent.data
        if (uri == null) {
            finishNoAnim()
            return
        }
        pdfUri = uri

        lifecycleScope.launch {
            try {
                val handle = PdfDocumentHandle.open(this@PdfViewerActivity, uri)
                pdfHandle = handle
                adapter.setDocument(handle)
                if (handle.pageCount > 0) {
                    updateIndicator(1, handle.pageCount)
                } else {
                    binding.tvPageIndicator.text = "0 / 0"
                }
            } catch (e: Exception) {
                Toast.makeText(
                    this@PdfViewerActivity,
                    getString(R.string.export_note_error, e.message ?: "Unknown"),
                    Toast.LENGTH_LONG
                ).show()
                finishNoAnim()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        adapter.clear()
        pdfHandle?.close()
        pdfHandle = null
    }

    private fun updateIndicator(currentPage: Int, totalPages: Int) {
        binding.tvPageIndicator.text = getString(R.string.viewer_page_format, currentPage, totalPages)
    }

    private fun finishNoAnim() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
