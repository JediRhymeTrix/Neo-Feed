package com.saulhdev.feeder.ui.widgets

import android.os.SystemClock
import com.saulhdev.feeder.data.content.FeedPreferences
import com.saulhdev.feeder.data.weather.WeatherRepository
import com.saulhdev.feeder.data.weather.WeatherState
import com.saulhdev.feeder.manager.localrss.SyncRestClient
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

internal data class EnabledWidgets(val weather: Boolean, val stocks: Boolean, val sports: Boolean)

/** One application-scoped dispatcher for both menu and swipe gestures on either surface. */
internal class FeedRefresh(
    private val enabled: () -> EnabledWidgets,
    private val articles: suspend () -> Unit,
    private val weather: suspend () -> Unit,
    private val trackers: suspend (Boolean, Boolean) -> Unit,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val visible: suspend () -> Unit = {},
    val now: () -> ZonedDateTime = { ZonedDateTime.now() },
) {
    private val date = MutableStateFlow(now().toLocalDate())
    val today = date.asStateFlow()
    private var articleJob: Job? = null
    private var stockJob: Job? = null
    private var sportsJob: Job? = null
    private var weatherJob: Job? = null
    private var nextAttempt = 0L
    private var nextWeather = 0L

    suspend fun whileVisible() {
        date.value = now().toLocalDate()
        visible()
    }

    @Synchronized
    fun request() {
        date.value = now().toLocalDate()
        val now = elapsed()
        if (now < nextWeather) return
        nextWeather = now + 500 // collapse the same gesture arriving from both hosts
        val full = now >= nextAttempt
        if (full) nextAttempt = now + 5_000
        scope.launch { dispatch(enabled(), full) }
    }

    // A slow article sync or schedule download must not suppress another provider.
    @Synchronized
    private fun dispatch(targets: EnabledWidgets, full: Boolean) {
        if (full && articleJob?.isActive != true) articleJob = scope.launch { independently { articles() } }
        if (targets.weather && weatherJob?.isActive != true)
            weatherJob = scope.launch { independently { weather() } }
        if (!full) return
        if (targets.stocks && stockJob?.isActive != true)
            stockJob = scope.launch { independently { trackers(true, false) } }
        if (targets.sports && sportsJob?.isActive != true)
            sportsJob = scope.launch { independently { trackers(false, true) } }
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
) = widgetRefresh(prefs, weather, tiles) { feeds.syncAllFeeds(keepRunning = true) }

internal fun widgetRefresh(
    prefs: FeedPreferences, weather: WeatherRepository, tiles: MicroTileRepository,
    now: () -> ZonedDateTime = { ZonedDateTime.now() },
    articles: suspend () -> Unit,
): FeedRefresh {
    fun city() = prefs.weatherCity.getValue().ifBlank {
        (weather.weatherState.value as? WeatherState.Success)?.weather?.cityName.orEmpty()
    }
    suspend fun load(stocks: Boolean, sports: Boolean, manual: Boolean): Long {
        val location = city()
        val symbols = prefs.widgetSymbols.getValue()
        val teams = prefs.widgetTeams.getValue()
        val provider = prefs.stockDataProvider.getValue()
        tiles.load(stocks, sports, symbols, teams, location, provider, manual, stillEnabled = {
            EnabledWidgets(false,
                stocks && prefs.showStockTiles.getValue() && provider == prefs.stockDataProvider.getValue() &&
                    symbols == prefs.widgetSymbols.getValue(),
                sports && prefs.showSportsTiles.getValue() && teams == prefs.widgetTeams.getValue() &&
                    (teams.isNotBlank() || location == city()))
        })
        return tiles.nextCheck(stocks, symbols, provider)
    }

    return FeedRefresh(
        enabled = {
            EnabledWidgets(prefs.weatherProvider.getValue(), prefs.showStockTiles.getValue(), prefs.showSportsTiles.getValue())
        },
        now = now,
        articles = articles,
        weather = { weather.refreshWeather(manual = true).join() },
        trackers = { stocks, sports -> load(stocks, sports, manual = true) },
        visible = {
            // Only the resumed feed or fully open panel owns expiry timers. Repository locks
            // coalesce both surfaces, including races with a manual request.
            withContext(Dispatchers.IO) {
                supervisorScope {
                    launch {
                        prefs.weatherProvider.get().distinctUntilChanged().collectLatest { enabled ->
                            if (enabled) while (isActive) {
                                weather.refreshWeather().join()
                                delay(weather.nextCheck())
                            }
                        }
                    }
                    launch {
                        combine(prefs.showStockTiles.get(), prefs.widgetSymbols.get(),
                            prefs.stockDataProvider.get(), tiles.keyVersion) { enabled, symbols, source, version ->
                            if (enabled) Triple(symbols, source, version) else null
                        }.distinctUntilChanged().collectLatest { config ->
                            if (config != null) while (isActive) delay(load(true, false, false))
                        }
                    }
                    launch {
                        combine(prefs.showSportsTiles.get(), prefs.widgetTeams.get(),
                            prefs.weatherCity.get(), weather.weatherState) { enabled, teams, location, state ->
                            if (!enabled) null else teams.ifBlank {
                                location.ifBlank { (state as? WeatherState.Success)?.weather?.cityName.orEmpty() }
                            }
                        }.distinctUntilChanged().collectLatest { config ->
                            if (config != null) while (isActive) delay(load(false, true, false))
                        }
                    }
                }
            }
        },
    )
}
