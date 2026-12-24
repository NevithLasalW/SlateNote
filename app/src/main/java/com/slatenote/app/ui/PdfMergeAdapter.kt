package com.slatenote.app.ui

import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.slatenote.app.databinding.ItemPdfMergeFileBinding
import java.util.Collections

data class MergePdfEntry(
    val uri: Uri,
    val fileName: String,
    val pageCount: Int
)

class PdfMergeAdapter(
    private val onRemove: (Int) -> Unit
) : RecyclerView.Adapter<PdfMergeAdapter.MergeViewHolder>() {

    private val items = mutableListOf<MergePdfEntry>()

    fun setItems(newItems: List<MergePdfEntry>) {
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

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MergeViewHolder {
        val binding = ItemPdfMergeFileBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return MergeViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MergeViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class MergeViewHolder(
        private val binding: ItemPdfMergeFileBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        init {
            binding.btnRemove.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onRemove(pos)
            }
        }

        fun bind(entry: MergePdfEntry) {
            binding.tvFileName.text = entry.fileName
            binding.tvPageCount.text = "${entry.pageCount} pages"
        }
    }
}
