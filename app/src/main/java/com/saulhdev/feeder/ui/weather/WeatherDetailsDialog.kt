package com.saulhdev.feeder.ui.weather

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.saulhdev.feeder.data.weather.WeatherState
import com.saulhdev.feeder.data.weather.WeatherRepository
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.weather.WeatherCode
import com.saulhdev.feeder.data.weather.WeatherData
import com.saulhdev.feeder.data.weather.apparentLabel
import com.saulhdev.feeder.data.weather.humidityLabel
import com.saulhdev.feeder.data.weather.precipLabel
import com.saulhdev.feeder.data.weather.windLabel
import com.saulhdev.feeder.ui.theme.LocalFrostedFeed
import kotlin.math.roundToInt
import androidx.compose.ui.text.style.TextDecoration
import com.saulhdev.feeder.ui.widgets.WidgetSource
import com.saulhdev.feeder.ui.widgets.WidgetTimestamps
import com.saulhdev.feeder.ui.widgets.open
import com.saulhdev.feeder.ui.widgets.providerHome
import com.saulhdev.feeder.ui.widgets.forecastSource
import com.saulhdev.feeder.ui.widgets.localStamp
import com.saulhdev.feeder.data.weather.NWS_ID

@Composable
fun WeatherDetailsDialog(repo: WeatherRepository, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val currentColors = rememberUpdatedState(MaterialTheme.colorScheme)
    val currentFrosted = rememberUpdatedState(LocalFrostedFeed.current)
    val currentDismiss = rememberUpdatedState(onDismiss)
    DisposableEffect(context, repo) {
        val dialog = WeatherDialogHelper.showDetails(
            context, { repo.weatherState.collectAsState().value }, { currentColors.value }, { currentFrosted.value },
            reload = { repo.refreshWeather(manual = true) },
            onDismiss = { currentDismiss.value() },
        )
        onDispose {
            dialog?.setOnDismissListener(null)
            dialog?.dismiss()
        }
    }
}

internal enum class WeatherDetailMetric { HUMIDITY, WIND, PRECIPITATION, RANGE, RAIN_CHANCE }

internal fun weatherDetailMetrics(weather: WeatherData): List<Pair<WeatherDetailMetric, String>> =
    buildList {
        add(WeatherDetailMetric.HUMIDITY to weather.humidityLabel())
        add(WeatherDetailMetric.WIND to weather.windLabel())
        add(WeatherDetailMetric.PRECIPITATION to
            if (weather.precipitation.isFinite() && weather.precipitation >= 0) weather.precipLabel() else "—")
        if (weather.rangeAvailable && weather.maxTemp.isFinite() && weather.minTemp.isFinite())
            add(WeatherDetailMetric.RANGE to "${weather.maxTemp.roundToInt()}° / ${weather.minTemp.roundToInt()}°")
        weather.rainChance?.takeIf { it in 0..100 }?.let { add(WeatherDetailMetric.RAIN_CHANCE to "$it%") }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WeatherDetailsContent(state: WeatherState, reload: (() -> Job)?, onClose: () -> Unit) {
    val weather = (state as? WeatherState.Success)?.weather
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    val palette = MaterialTheme.colorScheme
    val frosted = LocalFrostedFeed.current
    val base = if (frosted) lerp(palette.surfaceContainerHigh, palette.primaryContainer, .18f)
        else palette.surfaceContainerHigh
    val availableHeight = LocalConfiguration.current.screenHeightDp.coerceAtLeast(210)
    Surface(shape = MaterialTheme.shapes.extraLarge, color = base, contentColor = palette.onSurface) {
        Column(Modifier.heightIn(max = (availableHeight * .84f).dp).padding(horizontal = 18.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 16.dp)) {
                if (weather == null) {
                    Text(stringResource(R.string.weather_details_title), style = MaterialTheme.typography.titleLarge)
                    when (state) {
                        is WeatherState.Error -> {
                            WeatherFailure(state.message)
                            WeatherFooter(null, forecastSource(state.providerId, state.latitude, state.longitude)
                                ?: providerHome(state.providerId))
                        }
                        WeatherState.LocationPermissionRequired -> Text(stringResource(R.string.weather_location_permission_required))
                        else -> Text(stringResource(R.string.weather_loading))
                    }
                } else {
                    ForecastDetails(weather, base)
                }
            }
            Row(Modifier.align(Alignment.End).padding(top = 4.dp, bottom = 6.dp)) {
                if (reload != null && (state is WeatherState.Error || weather != null)) {
                    TextButton(enabled = !refreshing, onClick = {
                        if (!refreshing) {
                            refreshing = true
                            scope.launch {
                                try { reload().join() } finally { refreshing = false }
                            }
                        }
                    }) {
                        Text(stringResource(if (refreshing) R.string.weather_loading else R.string.action_reload))
                    }
                }
                TextButton(onClick = onClose) { Text(stringResource(android.R.string.ok)) }
            }
        }
    }
}

@Composable
private fun ForecastDetails(weather: WeatherData, base: androidx.compose.ui.graphics.Color) {
    val palette = MaterialTheme.colorScheme
    val splash = if (weather.isDay) palette.primaryContainer else palette.tertiaryContainer
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_weather_location), null, Modifier.size(20.dp), tint = palette.primary)
        Text(weather.cityName, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold)
    }
    Spacer(Modifier.height(12.dp))
    Surface(shape = MaterialTheme.shapes.large, color = base) {
        Row(
            Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(lerp(base, splash, .55f), base))).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource(WeatherCode.getIconRes(weather.weatherCode, weather.isDay)), null, Modifier.size(48.dp))
            Column(Modifier.padding(start = 12.dp)) {
                Text("${weather.temperature.roundToInt()}${weather.unit}", style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold)
                Text(stringResource(WeatherCode.getDescriptionRes(weather.weatherCode)), style = MaterialTheme.typography.bodyMedium)
                if (weather.apparentAvailable) Text(stringResource(R.string.weather_feels_like, weather.apparentLabel()),
                    style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant)
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    weather.failure?.let { WeatherFailure(it) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        weatherDetailMetrics(weather).forEach { (metric, value) ->
            val label = stringResource(when (metric) {
                WeatherDetailMetric.HUMIDITY -> R.string.weather_detail_humidity
                WeatherDetailMetric.WIND -> R.string.weather_detail_wind
                WeatherDetailMetric.PRECIPITATION -> R.string.weather_detail_precipitation
                WeatherDetailMetric.RANGE -> R.string.weather_detail_range
                WeatherDetailMetric.RAIN_CHANCE -> R.string.weather_detail_rain_chance
            })
            Surface(shape = MaterialTheme.shapes.medium, color = palette.secondaryContainer,
                contentColor = palette.onSecondaryContainer) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                    Text(label, style = MaterialTheme.typography.labelSmall)
                    Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    if (weather.hourly.isNotEmpty()) {
        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = palette.outlineVariant)
        Text(stringResource(R.string.weather_forecast_hourly), style = MaterialTheme.typography.titleSmall)
        LazyRow(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(weather.hourly) { hour ->
                Surface(shape = MaterialTheme.shapes.medium, color = palette.surfaceContainerHighest) {
                    Column(Modifier.widthIn(min = 56.dp).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(hour.time, style = MaterialTheme.typography.labelSmall, color = palette.onSurfaceVariant)
                        Image(painterResource(WeatherCode.getIconRes(hour.weatherCode, hour.isDay)), null,
                            Modifier.padding(vertical = 4.dp).size(24.dp))
                        Text("${hour.temperature.roundToInt()}${weather.unit}", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
    val locale = LocalConfiguration.current.locales[0]
    weather.daily.forEach { day ->
        val date = runCatching { java.time.LocalDate.parse(day.date) }.getOrNull() ?: return@forEach
        if (!day.high.isFinite() || !day.low.isFinite() || day.low > day.high) return@forEach
        val heading = date.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", locale))
        val range = stringResource(R.string.weather_max_min,
            "${day.high.roundToInt()}${weather.unit}", "${day.low.roundToInt()}${weather.unit}")
        val condition = day.code?.let { stringResource(WeatherCode.getDescriptionRes(it)) }
        Text(listOfNotNull(heading, condition, range).joinToString("  ·  "),
            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
    }
    WeatherFooter(weather, weather.forecastSource())
}

@Composable
private fun WeatherFailure(message: String) {
    Text(message, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error)
}

@Composable
private fun WeatherFooter(weather: WeatherData?, source: WidgetSource?) {
    val context = LocalContext.current
    val style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
    WidgetTimestamps(weather?.lastUpdatedMillis ?: 0L, weather?.fetchedMillis ?: 0L, style)
    weather?.providerMillis?.let {
        val label = if (weather.providerId == NWS_ID) "Forecast starts" else "Provider time"
        Text("$label · " + localStamp(it), style = style)
    }
    val notes = listOfNotNull(
        if (weather?.cached == true) "Cached forecast" else null,
        if (weather?.previousLocation == true) "Last known area" else null,
    )
    if (notes.isNotEmpty()) Text(notes.joinToString(" · "), style = style)
    if (source == null) {
        Text(listOfNotNull(weather?.source?.takeIf { it.isNotBlank() }, "Source link unavailable")
            .joinToString(" · "), style = style)
    } else {
        TextButton(onClick = { source.open(context) }, contentPadding = PaddingValues(0.dp)) {
            Text(source.label, style = MaterialTheme.typography.labelMedium, textDecoration = TextDecoration.Underline)
        }
    }
}
