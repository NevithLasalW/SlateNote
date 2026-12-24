package com.slatenote.app.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.slatenote.app.databinding.ItemPdfImageBinding
import com.slatenote.app.pdf.ImageColorFilter
import com.slatenote.app.pdf.ImageDecoderUtil
import com.slatenote.app.pdf.PdfImageItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections

/**
 * Lightweight RecyclerView adapter displaying <=240px thumbnails with live rotation/flip/filter preview.
 */
class PdfImageAdapter(
    private val resolver: ContentResolver,
    private val scope: CoroutineScope,
    private val onPreview: (Int) -> Unit,
    private val onRotate: (Int) -> Unit,
    private val onFlip: (Int) -> Unit,
    private val onRemove: (Int) -> Unit
) : RecyclerView.Adapter<PdfImageAdapter.ImageViewHolder>() {

    private val items = mutableListOf<PdfImageItem>()
    private var activeFilter: ImageColorFilter = ImageColorFilter.ORIGINAL

    fun setItems(newItems: List<PdfImageItem>, filter: ImageColorFilter = activeFilter) {
        activeFilter = filter
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    fun moveItem(fromPos: Int, toPos: Int) {
        if (fromPos in items.indices && toPos in items.indices) {
            Collections.swap(items, fromPos, toPos)
            notifyItemMoved(fromPos, toPos)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ImageViewHolder {
        val binding = ItemPdfImageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ImageViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ImageViewHolder, position: Int) {
        holder.bind(items[position], position)
    }

    override fun onViewRecycled(holder: ImageViewHolder) {
        super.onViewRecycled(holder)
        holder.clearThumbnail()
    }

    override fun getItemCount(): Int = items.size

    inner class ImageViewHolder(
        private val binding: ItemPdfImageBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private var loadJob: Job? = null
        private var currentBitmap: Bitmap? = null

        init {
            binding.ivThumb.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onPreview(pos)
            }
            binding.btnRotate.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onRotate(pos)
            }
            binding.btnFlip.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onFlip(pos)
            }
            binding.btnRemove.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onRemove(pos)
            }
        }

        fun bind(item: PdfImageItem, position: Int) {
            binding.tvPageNumber.text = "Page ${position + 1}"
            val infoParts = mutableListOf<String>()
            if (item.rotationDeg != 0) infoParts.add("${item.rotationDeg}°")
            if (item.flipHorizontal) infoParts.add("Flipped")
            binding.tvSubInfo.text = if (infoParts.isEmpty()) {
                "Tap image to preview · Drag to reorder"
            } else {
                infoParts.joinToString(" · ")
            }

            clearThumbnail()
            val filter = activeFilter
            loadJob = scope.launch {
                val thumb = withContext(Dispatchers.IO) {
                    try {
                        ImageDecoderUtil.decodeThumbnail(
                            resolver = resolver,
                            uri = item.uri,
                            extraRotationDeg = item.rotationDeg,
                            flipHorizontal = item.flipHorizontal,
                            colorFilter = filter
                        )
                    } catch (_: Exception) {
                        null
                    }
                }
                if (thumb != null) {
                    currentBitmap = thumb
                    binding.ivThumb.setImageBitmap(thumb)
                }
            }
        }

        fun clearThumbnail() {
            loadJob?.cancel()
            loadJob = null
            binding.ivThumb.setImageDrawable(null)
            currentBitmap?.recycle()
            currentBitmap = null
        }
    }
}
