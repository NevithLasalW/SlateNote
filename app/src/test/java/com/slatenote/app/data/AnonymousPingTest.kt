package com.slatenote.app.data

import kotlinx.coroutines.runBlocking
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
class AnonymousPingTest {

    @Test
    fun skipsWhenUrlBlankOrDisabled() = runBlocking {
        val prefs = AppPreferences(RuntimeEnvironment.getApplication())
        var callCount = 0

        val blankResult = AnonymousPing.pingIfNeeded(
            prefs = prefs,
            pingUrl = "",
            todayDateProvider = { "2026-12-24" },
            httpGet = {
                callCount++
                200
            }
        )
        assertFalse(blankResult)
        assertEquals(0, callCount)

        prefs.anonymousStatsEnabled = false
        val disabledResult = AnonymousPing.pingIfNeeded(
            prefs = prefs,
            pingUrl = "https://example.com/ping",
            todayDateProvider = { "2026-12-24" },
            httpGet = {
                callCount++
                200
            }
        )
        assertFalse(disabledResult)
        assertEquals(0, callCount)
    }

    @Test
    fun pingsOncePerCalendarDayAndRetriesAfterFailure() = runBlocking {
        val prefs = AppPreferences(RuntimeEnvironment.getApplication())
        prefs.anonymousStatsEnabled = true
        prefs.lastPingDate = ""

        var currentDay = "2026-12-24"
        var callCount = 0
        var lastUrl = ""

        // Non-2xx should NOT record lastPingDate
        val failed = AnonymousPing.pingIfNeeded(
            prefs = prefs,
            pingUrl = "https://example.com/ping",
            versionName = "1.0.0",
            sdkInt = 26,
            todayDateProvider = { currentDay },
            httpGet = { url ->
                callCount++
                lastUrl = url
                503
            }
        )
        assertFalse(failed)
        assertEquals("", prefs.lastPingDate)

        // 200 OK succeeds and records today's date
        val okDay1 = AnonymousPing.pingIfNeeded(
            prefs = prefs,
            pingUrl = "https://example.com/ping",
            versionName = "1.0.0",
            sdkInt = 26,
            todayDateProvider = { currentDay },
            httpGet = { url ->
                callCount++
                lastUrl = url
                200
            }
        )
        assertTrue(okDay1)
        assertEquals("2026-12-24", prefs.lastPingDate)
        assertTrue(lastUrl.contains("id="))
        assertTrue(lastUrl.contains("v=1.0.0"))
        assertTrue(lastUrl.contains("sdk=26"))

        // Second launch on same day is skipped
        val secondSameDay = AnonymousPing.pingIfNeeded(
            prefs = prefs,
            pingUrl = "https://example.com/ping",
            todayDateProvider = { currentDay },
            httpGet = {
                callCount++
                200
            }
        )
        assertFalse(secondSameDay)
        assertEquals(2, callCount)

        // Next calendar day pings again
        currentDay = "2026-12-25"
        val okDay2 = AnonymousPing.pingIfNeeded(
            prefs = prefs,
            pingUrl = "https://example.com/ping",
            todayDateProvider = { currentDay },
            httpGet = {
                callCount++
                204
            }
        )
        assertTrue(okDay2)
        assertEquals("2026-12-25", prefs.lastPingDate)
        assertEquals(3, callCount)
    }
}
