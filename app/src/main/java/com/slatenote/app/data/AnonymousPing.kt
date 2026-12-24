package com.slatenote.app.data

import android.os.Build
import com.slatenote.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Zero-bloat anonymous install & daily-active counter using java.net.HttpURLConnection.
 * Sends only a random UUID, app version, and Android SDK level at most once per calendar day.
 */
object AnonymousPing {

    private const val TIMEOUT_MS = 3000

    suspend fun pingIfNeeded(
        prefs: AppPreferences,
        pingUrl: String = BuildConfig.PING_URL,
        versionName: String = BuildConfig.VERSION_NAME,
        sdkInt: Int = Build.VERSION.SDK_INT,
        todayDateProvider: () -> String = { currentDateString() },
        httpGet: (String) -> Int = { url -> executeHttpGet(url) }
    ): Boolean = withContext(Dispatchers.IO) {
        if (pingUrl.isBlank()) return@withContext false
        if (!prefs.anonymousStatsEnabled) return@withContext false

        val today = todayDateProvider()
        if (prefs.lastPingDate == today) return@withContext false

        return@withContext try {
            val uuid = prefs.getOrCreateAnonymousInstallId()
            val sep = if ('?' in pingUrl) '&' else '?'
            val fullUrl = buildString {
                append(pingUrl)
                append(sep)
                append("id=").append(URLEncoder.encode(uuid, "UTF-8"))
                append("&v=").append(URLEncoder.encode(versionName, "UTF-8"))
                append("&sdk=").append(sdkInt)
            }
            val code = httpGet(fullUrl)
            if (code in 200..299) {
                prefs.lastPingDate = today
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun currentDateString(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    private fun executeHttpGet(urlString: String): Int {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
            }
            conn.responseCode
        } finally {
            conn?.disconnect()
        }
    }
}
