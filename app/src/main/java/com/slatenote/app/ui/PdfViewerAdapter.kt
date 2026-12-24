package com.slatenote.app.ui

import android.graphics.Bitmap
import android.util.LruCache
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.slatenote.app.databinding.ItemPdfViewerPageBinding
import com.slatenote.app.pdf.PdfDocumentHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Vertical RecyclerView adapter for lazy PDF page rendering.
 * Caps the in-memory LruCache strictly at 3 pages and cancels off-screen render jobs.
 */
class PdfViewerAdapter(
    private val scope: CoroutineScope
) : RecyclerView.Adapter<PdfViewerAdapter.PageViewHolder>() {

    private val pageCache = LruCache<Int, Bitmap>(MAX_CACHED_PAGES)
    private var handle: PdfDocumentHandle? = null
    private var totalPages: Int = 0

    fun setDocument(documentHandle: PdfDocumentHandle) {
        pageCache.evictAll()
        handle = documentHandle
        totalPages = documentHandle.pageCount
        notifyDataSetChanged()
    }

    fun clear() {
        pageCache.evictAll()
        handle = null
        totalPages = 0
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder {
        val binding = ItemPdfViewerPageBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return PageViewHolder(binding)
    }

    override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
        holder.bind(position)
    }

    override fun onViewRecycled(holder: PageViewHolder) {
        super.onViewRecycled(holder)
        holder.cancelRender()
    }

    override fun getItemCount(): Int = totalPages

    inner class PageViewHolder(
        private val binding: ItemPdfViewerPageBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private var renderJob: Job? = null

        fun bind(pageIndex: Int) {
            cancelRender()
            binding.ivPage.resetZoom()

            val cached = pageCache.get(pageIndex)
            if (cached != null && !cached.isRecycled) {
                binding.ivPage.setImageBitmap(cached)
                return
            }

            binding.ivPage.setImageDrawable(null)
            val pdf = handle ?: return
            renderJob = scope.launch {
                val bitmap = try {
                    pdf.renderPageAtDpi(pageIndex, VIEWER_DPI)
                } catch (_: Exception) {
                    null
                }
                if (bitmap != null) {
                    pageCache.put(pageIndex, bitmap)
                    binding.ivPage.setImageBitmap(bitmap)
                }
            }
        }

        fun cancelRender() {
            renderJob?.cancel()
            renderJob = null
        }
    }

    companion object {
        private const val MAX_CACHED_PAGES = 3
        private const val VIEWER_DPI = 150
    }
}
