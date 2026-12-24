package com.slatenote.app.data

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    AMOLED,
    SEPIA,
    MIDNIGHT
}

enum class EditorFontSize(val bodySp: Float) {
    SMALL(13f),
    MEDIUM(15f),
    LARGE(18f)
}

enum class LaunchFocus {
    TITLE,
    BODY
}

/**
 * Lightweight SharedPreferences wrapper for user preferences.
 * Holds only application-scoped SharedPreferences (never Activity or View).
 */
class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = enumValueOfOrDefault(prefs.getString(KEY_THEME, null), ThemeMode.SYSTEM)
        set(value) = prefs.edit().putString(KEY_THEME, value.name).apply()

    var editorFontSize: EditorFontSize
        get() = enumValueOfOrDefault(prefs.getString(KEY_FONT_SIZE, null), EditorFontSize.MEDIUM)
        set(value) = prefs.edit().putString(KEY_FONT_SIZE, value.name).apply()

    var useMonospace: Boolean
        get() = prefs.getBoolean(KEY_MONOSPACE, false)
        set(value) = prefs.edit().putBoolean(KEY_MONOSPACE, value).apply()

    var launchFocus: LaunchFocus
        get() = enumValueOfOrDefault(prefs.getString(KEY_LAUNCH_FOCUS, null), LaunchFocus.BODY)
        set(value) = prefs.edit().putString(KEY_LAUNCH_FOCUS, value.name).apply()

    var anonymousStatsEnabled: Boolean
        get() = prefs.getBoolean(KEY_ANONYMOUS_STATS_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_ANONYMOUS_STATS_ENABLED, value).apply()

    var lastPingDate: String
        get() = prefs.getString(KEY_LAST_PING_DATE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_PING_DATE, value).apply()

    fun getOrCreateAnonymousInstallId(): String {
        val existing = prefs.getString(KEY_ANONYMOUS_INSTALL_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_ANONYMOUS_INSTALL_ID, generated).apply()
        return generated
    }

    private inline fun <reified T : Enum<T>> enumValueOfOrDefault(raw: String?, default: T): T {
        if (raw == null) return default
        return try {
            enumValueOf<T>(raw)
        } catch (_: IllegalArgumentException) {
            default
        }
    }

    companion object {
        private const val PREFS_NAME = "slatenote_prefs"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_FONT_SIZE = "editor_font_size"
        private const val KEY_MONOSPACE = "use_monospace"
        private const val KEY_LAUNCH_FOCUS = "launch_focus"
        private const val KEY_ANONYMOUS_STATS_ENABLED = "anonymous_stats_enabled"
        private const val KEY_ANONYMOUS_INSTALL_ID = "anonymous_install_id"
        private const val KEY_LAST_PING_DATE = "last_ping_date"
    }
}
