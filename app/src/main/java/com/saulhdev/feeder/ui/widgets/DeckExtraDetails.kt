package com.saulhdev.feeder.ui.widgets

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.weather.WeatherCode
import com.saulhdev.feeder.data.weather.WeatherData
import com.saulhdev.feeder.data.weather.apparentLabel
import com.saulhdev.feeder.data.weather.humidityLabel
import com.saulhdev.feeder.data.weather.precipLabel
import com.saulhdev.feeder.data.weather.windLabel
import com.saulhdev.feeder.ui.theme.LocalFrostedFeed
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DeckWeatherExtra(
    weather: WeatherData, baseline: WidgetDensity, facts: Boolean, hours: Boolean, onClick: () -> Unit,
) {
    val future = if (hours) weather.hourly.drop(if (baseline == WidgetDensity.RICH) 6 else 0)
        .filter { it.time.isNotBlank() && it.temperature.isFinite() }.take(8)
        else emptyList()
    val values = if (facts) listOfNotNull(
        if (baseline == WidgetDensity.COMPACT && weather.apparentAvailable && weather.apparentTemperature.isFinite()) {
            stringResource(R.string.weather_feels_like, weather.apparentLabel())
        } else null,
        if (baseline == WidgetDensity.COMPACT && weather.windSpeed.isFinite() && weather.windSpeed >= 0) {
            weather.windLabel()
        } else null,
        if (baseline == WidgetDensity.COMPACT && weather.humidity in 0..100) {
            stringResource(R.string.weather_humidity_pill, weather.humidityLabel())
        } else null,
        if (baseline != WidgetDensity.RICH && weather.rainChance != null && weather.rainChance in 0..100) {
            stringResource(R.string.weather_chance_pill, weather.rainChance)
        } else null,
        if (weather.precipitation.isFinite() && weather.precipitation > 0) {
            stringResource(R.string.deck_weather_precip_amount, weather.precipLabel())
        } else null,
    ) else emptyList()
    if (future.isEmpty() && values.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh) {
        Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (values.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (value in values) {
                        Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerHighest) {
                            Text(value, Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
            if (future.isNotEmpty()) {
                Text(stringResource(if (baseline == WidgetDensity.RICH) R.string.deck_weather_later else R.string.deck_weather_next),
                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    for (hour in future) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(hour.time, style = MaterialTheme.typography.labelSmall)
                            Icon(painterResource(WeatherCode.getIconRes(hour.weatherCode, hour.isDay)),
                                stringResource(WeatherCode.getDescriptionRes(hour.weatherCode)),
                                Modifier.size(17.dp), tint = Color.Unspecified)
                            Text(if (hour.temperature.isFinite()) "${hour.temperature.roundToInt()}°" else "—",
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DeckStockExtra(tile: MicroTile, baseline: WidgetDensity, chart: Boolean) {
    val quote = (tile.details as? MicroTileDetails.Stock)?.quote ?: return
    val baselineSessions = when (baseline) {
        WidgetDensity.COMPACT -> 0
        WidgetDensity.BALANCED -> 12
        WidgetDensity.RICH -> 20
    }
    val history = quote.history.takeLast(28)
    val showChart = chart && history.size >= 2 && history.size > baselineSessions
    if (chart && !showChart) return
    val sessionStats = listOfNotNull(
        quote.open?.takeIf { it.isFinite() && it > 0 }?.let { value ->
            stringResource(R.string.deck_tracker_open, formatStockPrice(value), quote.currency)
        },
        quote.high?.takeIf { it.isFinite() && it > 0 }?.let { value ->
            stringResource(R.string.deck_tracker_high, formatStockPrice(value), quote.currency)
        },
        quote.low?.takeIf { it.isFinite() && it > 0 }?.let { value ->
            stringResource(R.string.deck_tracker_low, formatStockPrice(value), quote.currency)
        },
    )
    if (!showChart && sessionStats.isEmpty()) return
    val title = if (showChart) stringResource(R.string.deck_tracker_sessions, tile.title, history.size)
        else tile.title
    TrackerExtraPanel(tile, title) {
        val colors = MaterialTheme.colorScheme
        val secondary = colors.onSurfaceVariant
        if (showChart) {
            val direction = tile.stock?.direction ?: StockDirection.FLAT
            val tint = movementColor(direction, colors.surfaceContainerHigh.toArgb(), secondary.toArgb())
            AndroidView(factory = ::StockHistoryChart, modifier = Modifier.fillMaxWidth().height(32.dp),
                update = { it.bind(history, tint) })
        }
        if (sessionStats.isNotEmpty()) {
            Text(sessionStats.joinToString("  ·  "), style = MaterialTheme.typography.labelSmall, color = secondary)
        }
    }
}

@Composable
internal fun DeckSportsExtra(tile: MicroTile) {
    val game = (tile.details as? MicroTileDetails.Sports)?.game ?: return
    val formatted = remember(game) {
        val kickoff = game.kickoff?.atZone(ZoneId.systemDefault())
        kickoff?.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
            ?: game.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
    val status = if (game.scored) stringResource(R.string.deck_tracker_game_score,
        game.away, game.awayScore.toString(), game.home, game.homeScore.toString())
        else stringResource(R.string.deck_tracker_game_matchup, game.away, game.home)
    TrackerExtraPanel(tile, status) {
        Text(formatted, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TrackerExtraPanel(tile: MicroTile, title: String, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val palette = MaterialTheme.colorScheme
    val frosted = LocalFrostedFeed.current
    Surface(
        onClick = { showMicroTileDetails(context, tile, palette, frosted) },
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = palette.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium)
            content()
        }
    }
}
