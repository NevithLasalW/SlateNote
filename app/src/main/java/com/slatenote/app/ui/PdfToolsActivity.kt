package com.slatenote.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.slatenote.app.SlateNoteApp
import com.slatenote.app.databinding.ActivityPdfToolsBinding

class PdfToolsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfToolsBinding

    private val openPdfForViewerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val intent = Intent(this, PdfViewerActivity::class.java).apply {
                data = uri
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this, (application as SlateNoteApp).preferences.themeMode)
        super.onCreate(savedInstanceState)
        binding = ActivityPdfToolsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finishNoAnim() }
        binding.btnImageToPdf.setOnClickListener { launchTool(ImageToPdfActivity::class.java) }
        binding.btnMergePdfs.setOnClickListener { launchTool(PdfMergeActivity::class.java) }
        binding.btnSplitPdf.setOnClickListener { launchTool(PdfSplitActivity::class.java) }
        binding.btnCompressPdf.setOnClickListener { launchTool(PdfCompressActivity::class.java) }
        binding.btnPdfToImages.setOnClickListener { launchTool(PdfToImagesActivity::class.java) }
        binding.btnOpenViewer.setOnClickListener {
            openPdfForViewerLauncher.launch(arrayOf("application/pdf"))
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishNoAnim()
            }
        })
    }

    private fun launchTool(cls: Class<*>) {
        startActivity(Intent(this, cls))
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun finishNoAnim() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
