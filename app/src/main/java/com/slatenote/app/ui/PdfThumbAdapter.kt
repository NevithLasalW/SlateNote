package com.slatenote.app.ui

import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.slatenote.app.R
import com.slatenote.app.databinding.ItemPdfThumbBinding
import com.slatenote.app.pdf.PdfDocumentHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Lazy ~180px thumbnail grid adapter for toggling pages in PdfSplitActivity.
 */
class PdfThumbAdapter(
    private val scope: CoroutineScope,
    private val onTogglePage: (Int) -> Unit
) : RecyclerView.Adapter<PdfThumbAdapter.ThumbViewHolder>() {

    private var handle: PdfDocumentHandle? = null
    private var totalPages: Int = 0
    private var selectedPages: Set<Int> = emptySet()

    fun setDocument(documentHandle: PdfDocumentHandle?, selected: Set<Int>) {
        handle = documentHandle
        totalPages = documentHandle?.pageCount ?: 0
        selectedPages = selected
        notifyDataSetChanged()
    }

    fun updateSelection(selected: Set<Int>) {
        selectedPages = selected
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ThumbViewHolder {
        val binding = ItemPdfThumbBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ThumbViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ThumbViewHolder, position: Int) {
        holder.bind(position, position in selectedPages)
    }

    override fun onViewRecycled(holder: ThumbViewHolder) {
        super.onViewRecycled(holder)
        holder.clear()
    }

    override fun getItemCount(): Int = totalPages

    inner class ThumbViewHolder(
        private val binding: ItemPdfThumbBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private var loadJob: Job? = null
        private var currentBitmap: Bitmap? = null

        init {
            binding.root.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onTogglePage(pos)
            }
        }

        fun bind(pageIndex: Int, isSelected: Boolean) {
            binding.tvPageLabel.text = if (isSelected) "Page ${pageIndex + 1} ✓" else "Page ${pageIndex + 1}"
            binding.root.setBackgroundResource(
                if (isSelected) R.drawable.bg_note_row_selected else R.drawable.bg_note_row
            )
            clear()

            val pdf = handle ?: return
            loadJob = scope.launch {
                val bmp = try {
                    pdf.renderThumbnail(pageIndex, targetWidthPx = 180)
                } catch (_: Exception) {
                    null
                }
                if (bmp != null) {
                    currentBitmap = bmp
                    binding.ivPageThumb.setImageBitmap(bmp)
                }
            }
        }

        fun clear() {
            loadJob?.cancel()
            loadJob = null
            binding.ivPageThumb.setImageDrawable(null)
            currentBitmap?.recycle()
            currentBitmap = null
        }
    }
}
