package com.slatenote.app.ui

import android.app.Activity
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import com.slatenote.app.R
import com.slatenote.app.data.ThemeMode

/**
 * Applies System / Light / Dark / True AMOLED Black / Warm Sepia / Midnight Blue themes.
 */
object ThemeHelper {

    fun applyTheme(activity: Activity, mode: ThemeMode) {
        when (mode) {
            ThemeMode.LIGHT -> {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
                activity.setTheme(R.style.Theme_SlateNote)
            }
            ThemeMode.DARK -> {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
                activity.setTheme(R.style.Theme_SlateNote_Dark)
            }
            ThemeMode.AMOLED -> {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
                activity.setTheme(R.style.Theme_SlateNote_Amoled)
            }
            ThemeMode.SEPIA -> {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
                activity.setTheme(R.style.Theme_SlateNote_Sepia)
            }
            ThemeMode.MIDNIGHT -> {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
                activity.setTheme(R.style.Theme_SlateNote_Midnight)
            }
            ThemeMode.SYSTEM -> {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                val nightFlags = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                if (nightFlags == Configuration.UI_MODE_NIGHT_YES) {
                    activity.setTheme(R.style.Theme_SlateNote_Dark)
                } else {
                    activity.setTheme(R.style.Theme_SlateNote)
                }
            }
        }
    }
}
