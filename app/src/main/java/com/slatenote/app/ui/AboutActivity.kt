package com.slatenote.app.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.slatenote.app.R
import com.slatenote.app.SlateNoteApp
import com.slatenote.app.databinding.ActivityAboutBinding

class AboutActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAboutBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this, (application as SlateNoteApp).preferences.themeMode)
        super.onCreate(savedInstanceState)
        binding = ActivityAboutBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0.0"
        } catch (_: Exception) {
            "1.0.0"
        }
        binding.tvAppVersion.text = getString(
            R.string.about_app_version_format,
            getString(R.string.app_name),
            versionName
        )

        val githubUrl = getString(R.string.about_github_url)
        binding.rowGithub.setOnClickListener { openUrlSafely(githubUrl) }
        binding.rowGithub.setOnLongClickListener {
            copyUrlToClipboard(githubUrl)
            true
        }

        val linkedinUrl = getString(R.string.about_linkedin_url)
        binding.rowLinkedin.setOnClickListener { openUrlSafely(linkedinUrl) }
        binding.rowLinkedin.setOnLongClickListener {
            copyUrlToClipboard(linkedinUrl)
            true
        }

        binding.btnBack.setOnClickListener { finishNoAnim() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishNoAnim()
            }
        })
    }

    private fun openUrlSafely(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            copyUrlToClipboard(url)
        }
    }

    private fun copyUrlToClipboard(url: String) {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("url", url))
        Toast.makeText(this, R.string.link_copied_toast, Toast.LENGTH_SHORT).show()
    }

    private fun finishNoAnim() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
