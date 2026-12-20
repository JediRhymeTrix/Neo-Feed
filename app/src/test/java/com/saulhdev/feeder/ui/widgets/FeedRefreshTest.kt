package com.saulhdev.feeder.ui.widgets

import com.saulhdev.feeder.data.weather.weatherDue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Test

class FeedRefreshTest {
    @Test fun dispatchEnabledOnlyAndCoalesceAcrossHosts() {
        val calls = mutableListOf<String>()
        var enabled = EnabledWidgets(false, false, false)
        var now = 0L
        val busy = CompletableDeferred<Unit>()
        val refresh = FeedRefresh({ enabled }, { calls.add("articles"); busy.await() },
            { calls.add("weather"); error("offline") },
            { stocks, sports -> calls.add("$stocks/$sports") },
            { now }, CoroutineScope(Dispatchers.Unconfined))
        refresh.request()
        now += 10_000
        refresh.request()
        assertEquals(listOf("articles"), calls)
        busy.complete(Unit)
        enabled = EnabledWidgets(true, true, false)
        refresh.request()
        refresh.request()
        assertEquals(listOf("articles", "articles", "weather", "true/false"), calls)
        now += 6_000
        enabled = EnabledWidgets(false, false, true)
        refresh.request()
        assertEquals(listOf("articles", "false/true"), calls.takeLast(2))
    }

    @Test fun manualBypassesOnlySuccessfulCacheAndNeverRetryWindow() {
        val minute = 60_000L
        assertFalse(weatherDue(4 * minute, minute, minute, true, true))
        assertFalse(weatherDue(10 * minute, minute, minute, true, false))
        assertTrue(weatherDue(10 * minute, minute, minute, true, true))
        assertFalse(weatherDue(10 * minute, 9 * minute, minute, true, true))
        for (ttl in listOf(15 * minute, 60 * minute)) {
            assertFalse(trackerDue(59_999, ttl, true, true, ttl))
            assertTrue(trackerDue(minute, ttl, true, true, ttl))
            assertFalse(trackerDue(minute, ttl, true, false, ttl))
            assertFalse(trackerDue(minute, ttl, false, true, ttl))
            assertTrue(trackerDue(ttl, ttl, false, true, ttl))
        }
    }
}
