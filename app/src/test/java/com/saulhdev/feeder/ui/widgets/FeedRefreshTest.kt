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
        now += 6_000
        enabled = EnabledWidgets(true, true, false)
        refresh.request()
        refresh.request()
        assertEquals(listOf("articles", "articles", "weather", "true/false"), calls)
        now += 6_000
        enabled = EnabledWidgets(false, false, true)
        refresh.request()
        assertEquals(listOf("articles", "false/true"), calls.takeLast(2))
    }

    @Test fun pendingArticleAndSportsJobsOnlyBlockTheirOwnDuplicates() {
        var now = 0L
        val slow = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        val refresh = FeedRefresh({ EnabledWidgets(true, true, true) },
            { calls.add("articles"); slow.await() }, { calls.add("weather") },
            { stocks, sports ->
                if (stocks) calls.add("stocks")
                if (sports) { calls.add("sports"); slow.await() }
            }, { now }, CoroutineScope(Dispatchers.Unconfined))
        refresh.request()
        refresh.request()
        now += 6_000
        refresh.request()
        assertEquals(listOf("articles", "weather", "stocks", "sports", "weather", "stocks"), calls)
        slow.complete(Unit)
    }

    @Test fun manualWeatherDebouncesBurstsAndAutomaticRetriesBackOff() {
        val minute = 60_000L
        assertTrue(weatherDue(2 * minute, 0, minute, true, true))
        assertTrue(weatherDue(4 * minute, 0, minute, true, true))
        assertFalse(weatherDue(minute + 4_999, 0, minute, true, true))
        assertFalse(weatherDue(4 * minute, minute, 0, false, false))
        assertFalse(weatherDue(10 * minute, minute, minute, true, false))
        assertTrue(weatherDue(10 * minute, minute, minute, true, true))
        assertTrue(weatherDue(10 * minute, 9 * minute, minute, true, true))
        for (ttl in listOf(15 * minute, 60 * minute)) {
            assertFalse(trackerDue(59_999, ttl, true, true, ttl))
            assertTrue(trackerDue(minute, ttl, true, true, ttl))
            assertFalse(trackerDue(minute, ttl, true, false, ttl))
            assertFalse(trackerDue(minute, ttl, false, true, ttl))
            assertTrue(trackerDue(ttl, ttl, false, true, ttl))
        }
    }
}
