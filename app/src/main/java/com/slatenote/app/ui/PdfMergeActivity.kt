package com.slatenote.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.slatenote.app.R
import com.slatenote.app.SlateNoteApp
import com.slatenote.app.databinding.ActivityPdfMergeBinding
import com.slatenote.app.pdf.PdfDocumentHandle
import com.slatenote.app.pdf.PdfManipulationEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PdfMergeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfMergeBinding
    private lateinit var adapter: PdfMergeAdapter

    private val entries = mutableListOf<MergePdfEntry>()
    private var selectedDpi = 150
    private var mergeJob: Job? = null

    private val pickPdfsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            loadSelectedPdfs(uris)
        }
    }

    private val createMergedPdfLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        if (destUri != null && entries.isNotEmpty()) {
            startMerge(destUri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this, (application as SlateNoteApp).preferences.themeMode)
        super.onCreate(savedInstanceState)
        binding = ActivityPdfMergeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupRecyclerView()
        binding.btnBack.setOnClickListener { finishNoAnim() }
        binding.btnAddPdfs.setOnClickListener {
            pickPdfsLauncher.launch(arrayOf("application/pdf"))
        }
        binding.btnDpi.setOnClickListener {
            selectedDpi = if (selectedDpi == 150) 110 else 150
            updateDpiLabel()
        }
        binding.btnMerge.setOnClickListener {
            if (entries.size < 2) {
                Toast.makeText(this, R.string.merge_need_two, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            createMergedPdfLauncher.launch("merged_${System.currentTimeMillis()}.pdf")
        }

        updateDpiLabel()
        refreshList()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishNoAnim()
            }
        })
    }

    override fun onDestroy() {
        super.onDestroy()
        mergeJob?.cancel()
    }

    private fun setupRecyclerView() {
        adapter = PdfMergeAdapter { pos ->
            if (pos in entries.indices) {
                entries.removeAt(pos)
                refreshList()
            }
        }
        binding.rvFiles.layoutManager = LinearLayoutManager(this)
        binding.rvFiles.itemAnimator = null
        binding.rvFiles.adapter = adapter

        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0
        ) {
            override fun onMove(
                rv: RecyclerView,
                vh: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = vh.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from in entries.indices && to in entries.indices) {
                    val moved = entries.removeAt(from)
                    entries.add(to, moved)
                    adapter.moveItem(from, to)
                    return true
                }
                return false
            }

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) = Unit
        }).attachToRecyclerView(binding.rvFiles)
    }

    private fun loadSelectedPdfs(uris: List<Uri>) {
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    try {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    } catch (_: SecurityException) {
                    }
                    try {
                        val (name, _) = PdfDocumentHandle.queryFileNameAndSize(contentResolver, uri)
                        val count = PdfDocumentHandle.open(this@PdfMergeActivity, uri).use { it.pageCount }
                        MergePdfEntry(uri, name, count)
                    } catch (_: Exception) {
                        null
                    }
                }
            }
            entries.addAll(loaded)
            refreshList()
        }
    }

    private fun startMerge(destUri: Uri) {
        val progressDialog = AlertDialog.Builder(this)
            .setTitle(R.string.tool_merge_title)
            .setMessage(getString(R.string.merge_progress_format, 1, entries.size, 1))
            .setCancelable(false)
            .setNegativeButton(R.string.dialog_cancel) { _, _ -> mergeJob?.cancel() }
            .show()

        val sourceUris = entries.map { it.uri }
        mergeJob = lifecycleScope.launch {
            try {
                PdfManipulationEngine.mergePdfs(
                    context = this@PdfMergeActivity,
                    sourceUris = sourceUris,
                    destUri = destUri,
                    dpi = selectedDpi,
                    onProgress = { fileIdx, fileTotal, pageNum ->
                        withContext(Dispatchers.Main) {
                            progressDialog.setMessage(
                                getString(R.string.merge_progress_format, fileIdx, fileTotal, pageNum)
                            )
                        }
                    }
                )
                progressDialog.dismiss()
                Toast.makeText(this@PdfMergeActivity, R.string.pdf_saved_toast, Toast.LENGTH_SHORT).show()
                openInViewer(destUri)
            } catch (_: CancellationException) {
                progressDialog.dismiss()
            } catch (e: Exception) {
                progressDialog.dismiss()
                Toast.makeText(
                    this@PdfMergeActivity,
                    getString(R.string.export_note_error, e.message ?: "Unknown"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun openInViewer(uri: Uri) {
        val intent = Intent(this, PdfViewerActivity::class.java).apply {
            data = uri
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(intent)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun updateDpiLabel() {
        binding.btnDpi.text = "DPI: $selectedDpi"
    }

    private fun refreshList() {
        adapter.setItems(entries)
        binding.tvEmpty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        binding.btnMerge.isEnabled = entries.size >= 2
    }

    private fun finishNoAnim() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
