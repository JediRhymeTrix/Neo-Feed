package com.saulhdev.feeder.ui.widgets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.saulhdev.feeder.data.content.FeedPreferences
import com.saulhdev.feeder.data.weather.WeatherRepository
import com.saulhdev.feeder.data.weather.WeatherState
import com.saulhdev.feeder.ui.weather.WeatherWidget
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
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widthDp = if (maxWidth.value.isFinite()) maxWidth.value.roundToInt()
            else configuration.screenWidthDp
        val sideBySide = useWideWidgetDeck(widthDp, density.fontScale, weatherVisible, trackersEnabled)

        // Always compose the two slots in the same order. A fold or resize changes only
        // their measured geometry, not weather permission state or tracker fetch effects.
        Layout(
            modifier = Modifier.fillMaxWidth(),
            content = {
                Box {
                    if (weatherEnabled) WeatherWidget(prefs = prefs, weatherRepo = weatherRepo)
                }
                Box {
                    if (trackersEnabled) {
                        MicroTileRow(prefs = prefs, weatherRepo = weatherRepo, grid = sideBySide)
                    }
                }
            },
        ) { measurables, constraints ->
            val laneWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else widthDp.dp.roundToPx()
            val gutter = WIDGET_DECK_GAP_DP.dp.roundToPx().coerceAtMost(laneWidth)
            val weatherWidth = if (sideBySide) ((laneWidth - gutter) * WIDGET_WEATHER_FRACTION).roundToInt()
                else laneWidth.coerceAtMost(480.dp.roundToPx())
            val trackerWidth = if (sideBySide) laneWidth - gutter - weatherWidth else laneWidth
            val weather = measurables[0].measure(constraints.copy(
                minWidth = weatherWidth, maxWidth = weatherWidth, minHeight = 0,
            ))
            val trackers = measurables[1].measure(constraints.copy(
                minWidth = trackerWidth, maxWidth = trackerWidth, minHeight = 0,
            ))
            val gap = if (weather.height > 0 && trackers.height > 0) gutter else 0
            val contentHeight = if (sideBySide) maxOf(weather.height, trackers.height)
                else weather.height + gap + trackers.height
            layout(
                laneWidth.coerceIn(constraints.minWidth, constraints.maxWidth),
                contentHeight.coerceIn(constraints.minHeight, constraints.maxHeight),
            ) {
                weather.placeRelative(0, 0)
                if (sideBySide) trackers.placeRelative(if (weather.height > 0) weatherWidth + gutter else 0, 0)
                else trackers.placeRelative(0, weather.height + gap)
            }
        }
    }
}
