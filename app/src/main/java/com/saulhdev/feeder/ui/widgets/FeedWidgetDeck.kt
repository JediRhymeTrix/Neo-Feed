package com.saulhdev.feeder.ui.widgets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.saulhdev.feeder.data.content.FeedPreferences
import com.saulhdev.feeder.data.weather.WeatherRepository
import com.saulhdev.feeder.data.weather.WeatherState
import com.saulhdev.feeder.ui.weather.WeatherWidget
import com.saulhdev.feeder.ui.weather.WeatherDetailsDialog
import org.koin.compose.koinInject
import kotlin.math.roundToInt

/** Uses the feed pane's own width; a rail, article pane or vertical hinge can reduce it. */
@Composable
internal fun FeedWidgetDeck(
    prefs: FeedPreferences = koinInject(),
    weatherRepo: WeatherRepository = koinInject(),
) {
    val weatherEnabled by prefs.weatherProvider.getState()
    val stockEnabled by prefs.showStockTiles.getState()
    val sportsEnabled by prefs.showSportsTiles.getState()
    val trackersEnabled = stockEnabled || sportsEnabled
    if (!weatherEnabled && !trackersEnabled) return

    val permissionDismissed by prefs.weatherPermissionDismissed.getState()
    val weatherState by weatherRepo.weatherState.collectAsState()
    val weatherVisible = weatherEnabled && weatherState != WeatherState.Idle &&
        !(weatherState == WeatherState.LocationPermissionRequired && permissionDismissed)
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val appHeightPx = LocalWindowInfo.current.containerSize.height
    val appHeightDp = with(density) { appHeightPx.toDp().value.roundToInt() }
        .takeIf { it > 0 } ?: configuration.screenHeightDp
    val weatherMode by prefs.widgetWeatherDensity.getState()
    val stockMode by prefs.widgetStockDensity.getState()
    val activeStockProvider by prefs.stockDataProvider.getState()
    val sportsMode by prefs.widgetSportsDensity.getState()
    var showExtraWeatherDetails by remember { mutableStateOf(false) }
    val extraWeather = (weatherState as? WeatherState.Success)?.weather
    if (showExtraWeatherDetails && extraWeather != null) {
        WeatherDetailsDialog(extraWeather) { showExtraWeatherDetails = false }
    }
    val trackerSnapshot = remember { mutableStateOf(emptyList<MicroTile>()) }
    val reportTrackers: (List<MicroTile>) -> Unit = remember {
        { loaded -> trackerSnapshot.value = loaded }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widthDp = if (maxWidth.value.isFinite()) maxWidth.value.roundToInt()
            else configuration.screenWidthDp
        val sideBySide = useWideWidgetDeck(widthDp, density.fontScale, weatherVisible, trackersEnabled)

        // The two natural slots are always measured once, with the same keys. Supplemental
        // content uses independent slots so it can never influence the next height comparison.
        SubcomposeLayout(Modifier.fillMaxWidth()) { constraints ->
            val laneWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else widthDp.dp.roundToPx()
            val gutter = WIDGET_DECK_GAP_DP.dp.roundToPx().coerceAtMost(laneWidth)
            val weatherWidth = if (sideBySide) ((laneWidth - gutter) * WIDGET_WEATHER_FRACTION).roundToInt()
                else laneWidth.coerceAtMost(480.dp.roundToPx())
            val trackerWidth = if (sideBySide) laneWidth - gutter - weatherWidth else laneWidth
            val weather = subcompose("weather-natural") {
                Box {
                    if (weatherEnabled) WeatherWidget(prefs = prefs, weatherRepo = weatherRepo)
                }
            }.single().measure(constraints.copy(minWidth = weatherWidth, maxWidth = weatherWidth, minHeight = 0))
            val trackers = subcompose("trackers-natural") {
                Box {
                    if (trackersEnabled) {
                        MicroTileRow(
                            prefs = prefs,
                            weatherRepo = weatherRepo,
                            grid = sideBySide,
                            onWideTiles = reportTrackers.takeIf { sideBySide },
                        )
                    }
                }
            }.single().measure(constraints.copy(minWidth = trackerWidth, maxWidth = trackerWidth, minHeight = 0))

            val gap = if (weather.height > 0 && trackers.height > 0) gutter else 0
            val expansion = decideWideDeckExpansion(
                sideBySide && gap > 0,
                weather.height.toDp().value.roundToInt(),
                trackers.height.toDp().value.roundToInt(),
            )
            val weatherData = (weatherState as? WeatherState.Success)?.weather
            val weatherBudget = minOf(expansion.weatherExtraDp.dp.roundToPx(), trackers.height - weather.height) - gap
            val trackerBudget = minOf(expansion.trackersExtraDp.dp.roundToPx(), weather.height - trackers.height) - gap

            fun measureExtra(
                key: String, width: Int, budget: Int, content: @Composable () -> Unit,
            ): Placeable? {
                if (budget <= 0) return null
                // Measure natural height and place only if it really fits; don't clip or force size.
                return subcompose(key) { Box { content() } }.single()
                    .measure(Constraints.fixedWidth(width)).takeIf { it.height in 1..budget }
            }

            val weatherExtra = if (weatherData != null && weatherMode == "auto" && weatherBudget > 0) {
                val baselineDensity = resolveWidgetDensity(
                    weatherMode, weatherWidth.toDp().value.roundToInt(), appHeightDp, density.fontScale,
                )
                measureExtra("weather-extra-full", weatherWidth, weatherBudget) {
                    DeckWeatherExtra(weatherData, baselineDensity, facts = true, hours = true) { showExtraWeatherDetails = true }
                } ?: measureExtra("weather-extra-hours", weatherWidth, weatherBudget) {
                    DeckWeatherExtra(weatherData, baselineDensity, facts = false, hours = true) { showExtraWeatherDetails = true }
                } ?: measureExtra("weather-extra-facts", weatherWidth, weatherBudget) {
                    DeckWeatherExtra(weatherData, baselineDensity, facts = true, hours = false) { showExtraWeatherDetails = true }
                }
            } else null
            val trackerExtra = if (trackerBudget > 0) {
                val trackerLaneDp = trackerWidth.toDp().value.roundToInt()
                val baselineTrackerDensity = resolveWidgetDensity(
                    "auto", trackerLaneDp, configuration.screenHeightDp, density.fontScale,
                )
                val tiles = trackerSnapshot.value
                val stockCandidates = if (stockEnabled && stockMode == "auto") {
                    tiles.filter { (it.details as? MicroTileDetails.Stock)?.quote?.provider == activeStockProvider }
                } else emptyList()
                val stock = stockCandidates.firstOrNull {
                    val quote = (it.details as MicroTileDetails.Stock).quote
                    (quote?.history?.size ?: 0) >= 2
                } ?: stockCandidates.firstOrNull {
                    val quote = (it.details as MicroTileDetails.Stock).quote
                    listOf(quote?.open, quote?.high, quote?.low).any { it != null && it.isFinite() && it > 0 }
                }
                val sport = tiles.firstOrNull {
                    sportsEnabled && sportsMode == "auto" && (it.details as? MicroTileDetails.Sports)?.game != null
                }
                stock?.let {
                    measureExtra("trackers-extra-chart", trackerWidth, trackerBudget) {
                        DeckStockExtra(it, baselineTrackerDensity, chart = true)
                    } ?: measureExtra("trackers-extra-metrics", trackerWidth, trackerBudget) {
                        DeckStockExtra(it, baselineTrackerDensity, chart = false)
                    }
                } ?: sport?.let {
                    measureExtra("trackers-extra-sport", trackerWidth, trackerBudget) { DeckSportsExtra(it) }
                }
            } else null

            val contentHeight = if (sideBySide) maxOf(weather.height, trackers.height)
                else weather.height + gap + trackers.height
            layout(
                laneWidth.coerceIn(constraints.minWidth, constraints.maxWidth),
                contentHeight.coerceIn(constraints.minHeight, constraints.maxHeight),
            ) {
                weather.placeRelative(0, 0)
                if (sideBySide) {
                    val trackerStart = if (weather.height > 0) weatherWidth + gutter else 0
                    trackers.placeRelative(trackerStart, 0)
                    weatherExtra?.placeRelative(0, weather.height + gap)
                    trackerExtra?.placeRelative(trackerStart, trackers.height + gap)
                } else trackers.placeRelative(0, weather.height + gap)
            }
        }
    }
}
