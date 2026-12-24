package com.slatenote.app.ui

import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.slatenote.app.R
import com.slatenote.app.SlateNoteApp
import com.slatenote.app.data.BackupManager
import com.slatenote.app.data.EditorFontSize
import com.slatenote.app.data.LaunchFocus
import com.slatenote.app.data.ThemeMode
import com.slatenote.app.databinding.ActivitySettingsBinding
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private val app by lazy { application as SlateNoteApp }

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { destUri ->
        if (destUri != null) {
            lifecycleScope.launch {
                try {
                    val count = BackupManager.exportJsonBackup(
                        resolver = contentResolver,
                        destUri = destUri,
                        repository = app.repository
                    )
                    Toast.makeText(
                        this@SettingsActivity,
                        getString(R.string.backup_export_success, count),
                        Toast.LENGTH_SHORT
                    ).show()
                } catch (e: Exception) {
                    Toast.makeText(
                        this@SettingsActivity,
                        getString(R.string.backup_error, e.message ?: "Unknown"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { srcUri ->
        if (srcUri != null) {
            lifecycleScope.launch {
                try {
                    val imported = BackupManager.importJsonBackup(
                        resolver = contentResolver,
                        srcUri = srcUri,
                        repository = app.repository
                    )
                    Toast.makeText(
                        this@SettingsActivity,
                        getString(R.string.backup_import_success, imported),
                        Toast.LENGTH_SHORT
                    ).show()
                } catch (e: Exception) {
                    Toast.makeText(
                        this@SettingsActivity,
                        getString(R.string.backup_error, e.message ?: "Unknown"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this, app.preferences.themeMode)
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val prefs = app.preferences

        when (prefs.themeMode) {
            ThemeMode.SYSTEM -> binding.rbThemeSystem.isChecked = true
            ThemeMode.LIGHT -> binding.rbThemeLight.isChecked = true
            ThemeMode.DARK -> binding.rbThemeDark.isChecked = true
            ThemeMode.AMOLED -> binding.rbThemeAmoled.isChecked = true
            ThemeMode.SEPIA -> binding.rbThemeSepia.isChecked = true
            ThemeMode.MIDNIGHT -> binding.rbThemeMidnight.isChecked = true
        }
        binding.rgTheme.setOnCheckedChangeListener { _, checkedId ->
            val mode = when (checkedId) {
                R.id.rbThemeLight -> ThemeMode.LIGHT
                R.id.rbThemeDark -> ThemeMode.DARK
                R.id.rbThemeAmoled -> ThemeMode.AMOLED
                R.id.rbThemeSepia -> ThemeMode.SEPIA
                R.id.rbThemeMidnight -> ThemeMode.MIDNIGHT
                else -> ThemeMode.SYSTEM
            }
            if (prefs.themeMode != mode) {
                prefs.themeMode = mode
                recreate()
            }
        }

        when (prefs.editorFontSize) {
            EditorFontSize.SMALL -> binding.rbFontSmall.isChecked = true
            EditorFontSize.MEDIUM -> binding.rbFontMedium.isChecked = true
            EditorFontSize.LARGE -> binding.rbFontLarge.isChecked = true
        }
        binding.rgFontSize.setOnCheckedChangeListener { _, checkedId ->
            prefs.editorFontSize = when (checkedId) {
                R.id.rbFontSmall -> EditorFontSize.SMALL
                R.id.rbFontLarge -> EditorFontSize.LARGE
                else -> EditorFontSize.MEDIUM
            }
        }

        binding.cbMonospace.isChecked = prefs.useMonospace
        binding.cbMonospace.setOnCheckedChangeListener { _, isChecked ->
            prefs.useMonospace = isChecked
        }

        when (prefs.launchFocus) {
            LaunchFocus.TITLE -> binding.rbFocusTitle.isChecked = true
            LaunchFocus.BODY -> binding.rbFocusBody.isChecked = true
        }
        binding.rgFocus.setOnCheckedChangeListener { _, checkedId ->
            prefs.launchFocus = if (checkedId == R.id.rbFocusTitle) {
                LaunchFocus.TITLE
            } else {
                LaunchFocus.BODY
            }
        }

        binding.btnExportJson.setOnClickListener {
            exportBackupLauncher.launch("slatenote_backup_${System.currentTimeMillis()}.json")
        }
        binding.btnImportJson.setOnClickListener {
            importBackupLauncher.launch(arrayOf("application/json", "text/plain"))
        }

        binding.switchAnonStats.isChecked = prefs.anonymousStatsEnabled
        binding.switchAnonStats.setOnCheckedChangeListener { _, isChecked ->
            prefs.anonymousStatsEnabled = isChecked
        }

        binding.btnBack.setOnClickListener { finishNoAnim() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishNoAnim()
            }
        })
    }

    private fun finishNoAnim() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
