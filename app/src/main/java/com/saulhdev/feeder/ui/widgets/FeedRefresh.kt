package com.saulhdev.feeder.ui.widgets

import android.os.SystemClock
import com.saulhdev.feeder.data.content.FeedPreferences
import com.saulhdev.feeder.data.weather.WeatherRepository
import com.saulhdev.feeder.data.weather.WeatherState
import com.saulhdev.feeder.manager.localrss.SyncRestClient
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

internal data class EnabledWidgets(val weather: Boolean, val stocks: Boolean, val sports: Boolean)

/** One application-scoped dispatcher for both menu and swipe gestures on either surface. */
internal class FeedRefresh(
    private val enabled: () -> EnabledWidgets,
    private val articles: suspend () -> Unit,
    private val weather: () -> Unit,
    private val trackers: suspend (Boolean, Boolean) -> Unit,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val date = MutableStateFlow(LocalDate.now())
    val today = date.asStateFlow()
    private var active: Job? = null
    private var nextAttempt = 0L

    @Synchronized
    fun request() {
        date.value = LocalDate.now()
        val now = elapsed()
        if (active?.isActive == true || now < nextAttempt) return
        nextAttempt = now + 5_000
        active = scope.launch {
            val targets = enabled()
            supervisorScope {
                launch { independently { articles() } }
                if (targets.weather) launch { independently { weather() } }
                if (targets.stocks || targets.sports) launch {
                    independently { trackers(targets.stocks, targets.sports) }
                }
            }
        }
    }

    private suspend fun independently(action: suspend () -> Unit) {
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Each repository owns its error state. Never log provider URLs or keys here.
        }
    }
}

internal fun feedRefresh(
    prefs: FeedPreferences, feeds: SyncRestClient, weather: WeatherRepository, tiles: MicroTileRepository,
) = FeedRefresh(
    enabled = {
        EnabledWidgets(prefs.weatherProvider.getValue(), prefs.showStockTiles.getValue(), prefs.showSportsTiles.getValue())
    },
    articles = { feeds.syncAllFeeds(keepRunning = true) },
    weather = { weather.refreshWeather(manual = true) },
    trackers = { stocks, sports ->
        val city = prefs.weatherCity.getValue().ifBlank {
            (weather.weatherState.value as? WeatherState.Success)?.weather?.cityName.orEmpty()
        }
        val symbols = prefs.widgetSymbols.getValue()
        val teams = prefs.widgetTeams.getValue()
        val provider = prefs.stockDataProvider.getValue()
        tiles.load(stocks, sports, symbols, teams, city, provider, manual = true, stillEnabled = {
            // A provider or symbol change can happen while waiting on the shared repository.
            EnabledWidgets(false,
                prefs.showStockTiles.getValue() && provider == prefs.stockDataProvider.getValue() &&
                    symbols == prefs.widgetSymbols.getValue(),
                prefs.showSportsTiles.getValue() && teams == prefs.widgetTeams.getValue())
        })
    },
)
