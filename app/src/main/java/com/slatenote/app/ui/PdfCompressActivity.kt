package com.slatenote.app.ui

import android.net.Uri
import android.os.Bundle
import android.text.format.Formatter
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.slatenote.app.R
import com.slatenote.app.SlateNoteApp
import com.slatenote.app.databinding.ActivityPdfCompressBinding
import com.slatenote.app.pdf.PdfCompressPreset
import com.slatenote.app.pdf.PdfDocumentHandle
import com.slatenote.app.pdf.PdfManipulationEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PdfCompressActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfCompressBinding
    private var srcUri: Uri? = null
    private var compressJob: Job? = null

    private val pickPdfLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            srcUri = uri
            val (name, size) = PdfDocumentHandle.queryFileNameAndSize(contentResolver, uri)
            val sizeLabel = if (size > 0) Formatter.formatShortFileSize(this, size) else "Unknown size"
            binding.tvFileInfo.text = "$name ($sizeLabel)"
            binding.tvResult.visibility = View.GONE
        }
    }

    private val createCompressedLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        if (destUri != null) {
            runCompress(destUri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this, (application as SlateNoteApp).preferences.themeMode)
        super.onCreate(savedInstanceState)
        binding = ActivityPdfCompressBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finishNoAnim() }
        binding.btnPickPdf.setOnClickListener {
            pickPdfLauncher.launch(arrayOf("application/pdf"))
        }
        binding.btnCompress.setOnClickListener {
            if (srcUri == null) {
                Toast.makeText(this, R.string.split_no_file, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            createCompressedLauncher.launch("compressed_${System.currentTimeMillis()}.pdf")
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishNoAnim()
            }
        })
    }

    override fun onDestroy() {
        super.onDestroy()
        compressJob?.cancel()
    }

    private fun runCompress(destUri: Uri) {
        val source = srcUri ?: return
        val preset = when (binding.rgPreset.checkedRadioButtonId) {
            R.id.rbSmall -> PdfCompressPreset.SMALL_LMS
            R.id.rbExtreme -> PdfCompressPreset.EXTREME_GRAYSCALE
            else -> PdfCompressPreset.BALANCED
        }

        val progressDialog = AlertDialog.Builder(this)
            .setTitle(R.string.tool_compress_title)
            .setMessage("Compressing…")
            .setCancelable(false)
            .setNegativeButton(R.string.dialog_cancel) { _, _ -> compressJob?.cancel() }
            .show()

        compressJob = lifecycleScope.launch {
            try {
                val (before, after) = PdfManipulationEngine.compressPdf(
                    context = this@PdfCompressActivity,
                    srcUri = source,
                    destUri = destUri,
                    preset = preset,
                    onProgress = { cur, tot ->
                        withContext(Dispatchers.Main) {
                            progressDialog.setMessage(getString(R.string.img_pdf_progress_format, cur, tot))
                        }
                    }
                )
                progressDialog.dismiss()

                val beforeStr = if (before > 0) Formatter.formatShortFileSize(this@PdfCompressActivity, before) else "?"
                val afterStr = if (after > 0) Formatter.formatShortFileSize(this@PdfCompressActivity, after) else "?"
                val savedPct = if (before > 0 && after >= 0) {
                    (((before - after) * 100L) / before).coerceIn(0L, 100L)
                } else {
                    0L
                }
                binding.tvResult.visibility = View.VISIBLE
                binding.tvResult.text = "$beforeStr → $afterStr (saved $savedPct%)"
            } catch (_: CancellationException) {
                progressDialog.dismiss()
            } catch (e: Exception) {
                progressDialog.dismiss()
                Toast.makeText(
                    this@PdfCompressActivity,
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
