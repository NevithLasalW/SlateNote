package com.slatenote.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.TimeUnit

class RelativeTimeFormatterTest {

    @Test
    fun formatsMinutesHoursDaysAndDatesConcisely() {
        val now = 1_700_000_000_000L
        assertEquals("now", RelativeTimeFormatter.format(now - 20_000L, now))
        assertEquals("5m", RelativeTimeFormatter.format(now - TimeUnit.MINUTES.toMillis(5), now))
        assertEquals("3h", RelativeTimeFormatter.format(now - TimeUnit.HOURS.toMillis(3), now))
        assertEquals("2d", RelativeTimeFormatter.format(now - TimeUnit.DAYS.toMillis(2), now))
    }
}
