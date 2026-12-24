package com.slatenote.app.ui

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatEditText
import androidx.appcompat.widget.AppCompatTextView
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.slatenote.app.R
import com.slatenote.app.SlateNoteApp
import com.slatenote.app.data.AnonymousPing
import com.slatenote.app.data.NoteFilter
import com.slatenote.app.data.NoteSortOrder
import com.slatenote.app.data.ThemeMode
import com.slatenote.app.databinding.ActivityMainBinding
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory((application as SlateNoteApp).repository)
    }

    private lateinit var adapter: NotesAdapter
    private var renderedTags: List<String> = emptyList()
    private var renderedSelectedTag: String? = null
    private var appliedThemeMode: ThemeMode? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val themeMode = (application as SlateNoteApp).preferences.themeMode
        appliedThemeMode = themeMode
        ThemeHelper.applyTheme(this, themeMode)
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupRecyclerView()
        setupTopBar()
        setupSelectionBar()
        setupBackNavigation()

        binding.btnAddNote.setOnClickListener {
            openEditor(-1L)
        }

        if (savedInstanceState == null) {
            lifecycleScope.launch {
                AnonymousPing.pingIfNeeded((application as SlateNoteApp).preferences)
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    renderState(state)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val currentTheme = (application as SlateNoteApp).preferences.themeMode
        if (appliedThemeMode != null && appliedThemeMode != currentTheme) {
            recreate()
            return
        }
        viewModel.refresh()
    }

    private fun setupRecyclerView() {
        adapter = NotesAdapter(
            onClick = { summary ->
                if (viewModel.uiState.value.isMultiSelect) {
                    viewModel.toggleSelection(summary.id)
                } else {
                    openEditor(summary.id)
                }
            },
            onLongClick = { summary ->
                viewModel.enterSelection(summary.id)
            }
        )

        binding.rvNotes.layoutManager = LinearLayoutManager(this)
        binding.rvNotes.setHasFixedSize(true)
        binding.rvNotes.itemAnimator = null
        binding.rvNotes.adapter = adapter
    }

    private fun setupTopBar() {
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val text = s?.toString().orEmpty()
                binding.btnClearSearch.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
                viewModel.onSearchQueryChanged(text)
            }
        })

        binding.btnClearSearch.setOnClickListener {
            binding.etSearch.setText("")
        }

        binding.btnSort.setOnClickListener {
            viewModel.cycleSortOrder()
            val labelRes = when (viewModel.uiState.value.sortOrder) {
                NoteSortOrder.PINNED_UPDATED_DESC,
                NoteSortOrder.UPDATED_DESC -> R.string.sort_modified
                NoteSortOrder.CREATED_DESC -> R.string.sort_created
                NoteSortOrder.TITLE_ASC -> R.string.sort_title
            }
            Toast.makeText(this, labelRes, Toast.LENGTH_SHORT).show()
        }

        binding.btnOverflow.setOnClickListener { anchor ->
            showOverflowMenu(anchor)
        }
    }

    private fun setupSelectionBar() {
        binding.btnCloseSelection.setOnClickListener { viewModel.clearSelection() }
        binding.btnSelPin.setOnClickListener { viewModel.togglePinSelected() }
        binding.btnSelTags.setOnClickListener { showEditTagsDialog() }
        binding.btnSelArchive.setOnClickListener { viewModel.archiveSelected() }
        binding.btnSelTrash.setOnClickListener { viewModel.trashOrRestoreSelected() }
        binding.btnSelDeleteForever.setOnClickListener { viewModel.deleteForeverSelected() }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (viewModel.uiState.value.isMultiSelect) {
                    viewModel.clearSelection()
                } else {
                    finish()
                    @Suppress("DEPRECATION")
                    overridePendingTransition(0, 0)
                }
            }
        })
    }

    private fun showOverflowMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, MENU_ALL, 0, R.string.menu_all_notes)
        popup.menu.add(0, MENU_ARCHIVED, 1, R.string.menu_archived)
        popup.menu.add(0, MENU_TRASH, 2, R.string.menu_trash)
        popup.menu.add(0, MENU_PDF_TOOLS, 3, R.string.menu_pdf_tools)
        popup.menu.add(0, MENU_SETTINGS, 4, R.string.menu_settings)
        popup.menu.add(0, MENU_ABOUT, 5, R.string.menu_about)

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_ALL -> viewModel.setFilter(NoteFilter.ACTIVE)
                MENU_ARCHIVED -> viewModel.setFilter(NoteFilter.ARCHIVED)
                MENU_TRASH -> viewModel.setFilter(NoteFilter.TRASHED)
                MENU_PDF_TOOLS -> {
                    startActivity(Intent(this, PdfToolsActivity::class.java))
                    @Suppress("DEPRECATION")
                    overridePendingTransition(0, 0)
                }
                MENU_SETTINGS -> {
                    startActivity(Intent(this, SettingsActivity::class.java))
                    @Suppress("DEPRECATION")
                    overridePendingTransition(0, 0)
                }
                MENU_ABOUT -> {
                    startActivity(Intent(this, AboutActivity::class.java))
                    @Suppress("DEPRECATION")
                    overridePendingTransition(0, 0)
                }
            }
            true
        }
        popup.show()
    }

    private fun showEditTagsDialog() {
        val state = viewModel.uiState.value
        val existingTags = state.notes
            .firstOrNull { it.id in state.selectedIds }
            ?.tags
            .orEmpty()

        val input = AppCompatEditText(this).apply {
            setText(existingTags)
            setHint(R.string.dialog_tags_hint)
            setPadding(48, 32, 48, 32)
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_edit_tags_title)
            .setView(input)
            .setPositiveButton(R.string.dialog_save) { _, _ ->
                viewModel.updateTagsSelected(input.text?.toString().orEmpty())
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun renderState(state: MainUiState) {
        val listItems = state.notes.map { summary ->
            NoteListItem(summary = summary, isSelected = summary.id in state.selectedIds)
        }
        adapter.submitList(listItems)

        if (state.isMultiSelect) {
            binding.topBarNormal.visibility = View.GONE
            binding.topBarSelection.visibility = View.VISIBLE
            binding.tvSelectionCount.text = getString(R.string.selected_count_format, state.selectedIds.size)
            binding.btnSelPin.text = getString(
                if (state.allSelectedPinned) R.string.action_unpin else R.string.action_pin
            )
            binding.btnSelArchive.visibility = if (state.filter == NoteFilter.TRASHED) View.GONE else View.VISIBLE
            binding.btnSelArchive.text = getString(
                if (state.filter == NoteFilter.ARCHIVED) R.string.action_unarchive else R.string.action_archive
            )
            binding.btnSelTrash.text = getString(
                if (state.filter == NoteFilter.TRASHED) R.string.action_restore else R.string.action_trash
            )
            binding.btnSelDeleteForever.visibility =
                if (state.filter == NoteFilter.TRASHED) View.VISIBLE else View.GONE
        } else {
            binding.topBarSelection.visibility = View.GONE
            binding.topBarNormal.visibility = View.VISIBLE
        }

        renderTagBar(state.availableTags, state.selectedTag)

        if (state.notes.isEmpty()) {
            binding.tvEmpty.visibility = View.VISIBLE
            binding.tvEmpty.setText(
                when {
                    state.searchQuery.isNotBlank() -> R.string.empty_search
                    state.filter == NoteFilter.ARCHIVED -> R.string.empty_archived
                    state.filter == NoteFilter.TRASHED -> R.string.empty_trash
                    else -> R.string.empty_active
                }
            )
        } else {
            binding.tvEmpty.visibility = View.GONE
        }
    }

    private fun renderTagBar(tags: List<String>, selectedTag: String?) {
        if (tags.isEmpty()) {
            binding.hsvTags.visibility = View.GONE
            if (renderedTags.isNotEmpty()) {
                binding.llTags.removeAllViews()
                renderedTags = emptyList()
                renderedSelectedTag = null
            }
            return
        }

        binding.hsvTags.visibility = View.VISIBLE
        if (tags == renderedTags && selectedTag == renderedSelectedTag) {
            return
        }

        renderedTags = tags
        renderedSelectedTag = selectedTag
        binding.llTags.removeAllViews()

        val density = resources.displayMetrics.density
        val padH = (12 * density).toInt()
        val padV = (6 * density).toInt()
        val marginEnd = (6 * density).toInt()

        tags.forEach { tag ->
            val isSelected = tag == selectedTag
            val chip = AppCompatTextView(this).apply {
                text = "#$tag"
                textSize = 12f
                setPadding(padH, padV, padH, padV)
                setBackgroundResource(
                    if (isSelected) R.drawable.bg_tag_chip_selected else R.drawable.bg_tag_chip
                )
                setTextColor(
                    if (isSelected) {
                        ContextCompat.getColor(this@MainActivity, android.R.color.white)
                    } else {
                        val tv = TypedValue()
                        theme.resolveAttribute(R.attr.slateTextPrimary, tv, true)
                        tv.data
                    }
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, marginEnd, 0)
                }
                setOnClickListener { viewModel.toggleTag(tag) }
            }
            binding.llTags.addView(chip)
        }
    }

    private fun openEditor(noteId: Long) {
        val intent = Intent(this, EditorActivity::class.java).apply {
            putExtra(EditorActivity.EXTRA_NOTE_ID, noteId)
        }
        startActivity(intent)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val MENU_ALL = 1
        private const val MENU_ARCHIVED = 2
        private const val MENU_TRASH = 3
        private const val MENU_PDF_TOOLS = 4
        private const val MENU_SETTINGS = 5
        private const val MENU_ABOUT = 6
    }
}
