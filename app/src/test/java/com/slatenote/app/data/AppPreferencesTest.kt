package com.slatenote.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class AppPreferencesTest {

    @Test
    fun persistsThemeFontSizeMonospaceAndLaunchFocus() {
        val prefs = AppPreferences(RuntimeEnvironment.getApplication())

        // Defaults
        assertEquals(ThemeMode.SYSTEM, prefs.themeMode)
        assertEquals(EditorFontSize.MEDIUM, prefs.editorFontSize)
        assertFalse(prefs.useMonospace)
        assertEquals(LaunchFocus.BODY, prefs.launchFocus)

        // Updates
        prefs.themeMode = ThemeMode.AMOLED
        prefs.editorFontSize = EditorFontSize.LARGE
        prefs.useMonospace = true
        prefs.launchFocus = LaunchFocus.TITLE

        assertEquals(ThemeMode.AMOLED, prefs.themeMode)
        assertEquals(EditorFontSize.LARGE, prefs.editorFontSize)
        assertTrue(prefs.useMonospace)
        assertEquals(LaunchFocus.TITLE, prefs.launchFocus)
    }
}
