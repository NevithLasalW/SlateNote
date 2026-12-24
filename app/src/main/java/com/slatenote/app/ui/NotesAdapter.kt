package com.slatenote.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.slatenote.app.R
import com.slatenote.app.data.NoteSummary
import com.slatenote.app.databinding.ItemNoteBinding

data class NoteListItem(
    val summary: NoteSummary,
    val isSelected: Boolean
)

/**
 * Lightweight RecyclerView adapter bound to NoteSummary (160-char snippet projection).
 */
class NotesAdapter(
    private val onClick: (NoteSummary) -> Unit,
    private val onLongClick: (NoteSummary) -> Unit
) : ListAdapter<NoteListItem, NotesAdapter.NoteViewHolder>(DIFF_CALLBACK) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NoteViewHolder {
        val binding = ItemNoteBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return NoteViewHolder(binding, onClick, onLongClick)
    }

    override fun onBindViewHolder(holder: NoteViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class NoteViewHolder(
        private val binding: ItemNoteBinding,
        private val onClick: (NoteSummary) -> Unit,
        private val onLongClick: (NoteSummary) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        private var currentSummary: NoteSummary? = null

        init {
            binding.root.setOnClickListener {
                currentSummary?.let(onClick)
            }
            binding.root.setOnLongClickListener {
                currentSummary?.let(onLongClick)
                true
            }
        }

        fun bind(item: NoteListItem) {
            val summary = item.summary
            currentSummary = summary
            val ctx = binding.root.context

            binding.root.setBackgroundResource(
                if (item.isSelected) R.drawable.bg_note_row_selected else R.drawable.bg_note_row
            )
            binding.ivPin.visibility = if (summary.isPinned) View.VISIBLE else View.GONE
            binding.tvTitle.text = summary.title.ifBlank { ctx.getString(R.string.untitled_note) }
            binding.tvTimestamp.text = RelativeTimeFormatter.format(summary.updatedAt)

            if (summary.previewSnippet.isBlank()) {
                binding.tvSnippet.visibility = View.GONE
            } else {
                binding.tvSnippet.visibility = View.VISIBLE
                binding.tvSnippet.text = summary.previewSnippet
            }

            if (summary.tags.isBlank()) {
                binding.tvTags.visibility = View.GONE
            } else {
                binding.tvTags.visibility = View.VISIBLE
                binding.tvTags.text = summary.tags
                    .split(',')
                    .filter { it.isNotBlank() }
                    .joinToString("  ") { "#$it" }
            }
        }
    }

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<NoteListItem>() {
            override fun areItemsTheSame(oldItem: NoteListItem, newItem: NoteListItem): Boolean {
                return oldItem.summary.id == newItem.summary.id
            }

            override fun areContentsTheSame(oldItem: NoteListItem, newItem: NoteListItem): Boolean {
                return oldItem == newItem
            }
        }
    }
}
