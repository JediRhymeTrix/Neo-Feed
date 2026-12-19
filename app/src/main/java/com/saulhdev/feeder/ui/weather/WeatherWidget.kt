/*
 * This file is part of Neo Feed
 * Copyright (c) 2026   NeoApplications Team
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.saulhdev.feeder.ui.weather

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.content.FeedPreferences
import com.saulhdev.feeder.data.weather.HourlyWeather
import com.saulhdev.feeder.data.weather.WeatherCode
import com.saulhdev.feeder.data.weather.WeatherData
import com.saulhdev.feeder.data.weather.WeatherRepository
import com.saulhdev.feeder.data.weather.WeatherState
import com.saulhdev.feeder.ui.components.RoundButton
import com.saulhdev.feeder.ui.icons.Phosphor
import com.saulhdev.feeder.ui.icons.phosphor.X
import com.saulhdev.feeder.ui.widgets.resolveWidgetDensity
import org.koin.compose.koinInject
import com.saulhdev.feeder.data.weather.windLabel
import com.saulhdev.feeder.data.weather.humidityLabel
import com.saulhdev.feeder.data.weather.apparentLabel
import kotlin.math.roundToInt

@Composable
fun WeatherWidget(
    modifier: Modifier = Modifier,
    prefs: FeedPreferences = koinInject(),
    weatherRepo: WeatherRepository = koinInject(),
) {
    val showWeather by prefs.weatherProvider.get().collectAsState(initial = false)
    if (!showWeather) return
    val permissionDismissed by prefs.weatherPermissionDismissed.get().collectAsState(initial = true)
    val densityMode by prefs.widgetWeatherDensity.get().collectAsState(initial = "auto")

    val permissionLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestMultiplePermissions()
        ) { permissions ->
            val granted =
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
                    permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
            if (granted) {
                weatherRepo.refreshWeather(force = true)
            }
        }

    LaunchedEffect(Unit) {
        weatherRepo.refreshWeather(false)
    }

    val weatherState by weatherRepo.weatherState.collectAsState()
    var showDialog by remember { mutableStateOf(false) }

    when (val state = weatherState) {
        is WeatherState.Success -> {
            val configuration = LocalConfiguration.current
            val density = LocalDensity.current
            val heightPx = LocalWindowInfo.current.containerSize.height
            val windowHeight = with(density) { heightPx.toDp() }
            // LazyColumn measures items with unbounded height. Use the current window height
            // and the width actually allocated to this card (including a narrow list pane).
            BoxWithConstraints(modifier.fillMaxWidth()) {
                val widthDp = if (maxWidth.value.isFinite()) maxWidth.value.roundToInt()
                    else configuration.screenWidthDp
                val heightDp = if (windowHeight.value > 0f) windowHeight.value.roundToInt()
                    else configuration.screenHeightDp
                val tier = resolveWidgetDensity(densityMode, widthDp, heightDp, density.fontScale)
                val layout = weatherCardLayout("auto", "auto", tier)
                WeatherSuccessCard(
                    weather = state.weather,
                    layout = layout,
                    contentWidthDp = (widthDp - layout.paddingDp * 2).coerceAtLeast(0),
                    onClick = { showDialog = true },
                )
            }
            if (showDialog) {
                WeatherDetailsDialog(
                    weather = state.weather,
                    onDismiss = { showDialog = false },
                )
            }
        }

        is WeatherState.Loading -> {
            WeatherLoadingCard(modifier = modifier)
        }

        is WeatherState.Error -> {
            WeatherErrorCard(
                message = state.message,
                modifier = modifier,
                onClick = { weatherRepo.refreshWeather(force = true) },
            )
        }

        is WeatherState.LocationPermissionRequired -> {
            if (!permissionDismissed) {
                WeatherPermissionCard(
                    modifier = modifier,
                    onGrantClick = {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.ACCESS_FINE_LOCATION,
                            )
                        )
                    },
                    onDismiss = {
                        prefs.weatherPermissionDismissed.setValue(true)
                    },
                )
            }
        }

        is WeatherState.Idle -> {
            LaunchedEffect(Unit) { weatherRepo.refreshWeather(false) }
        }
    }
}

@Composable
private fun WeatherSuccessCard(
    weather: WeatherData,
    layout: WeatherCardLayout,
    contentWidthDp: Int,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (weather.isDay) colors.primaryContainer else colors.tertiaryContainer
    val fontScale = LocalDensity.current.fontScale
    val metrics = if (layout.detail == WeatherDetail.NOW) emptyList() else weatherMetrics(weather, layout.detail)
    val hours = if (layout.detail == WeatherDetail.FORECAST) weather.hourly.take(6) else emptyList()
    val source = weather.source.takeIf { layout.detail == WeatherDetail.FORECAST && it.isNotBlank() }
    val hasSupportingData = metrics.isNotEmpty() || hours.isNotEmpty()
    val split = useWideWeatherCard(contentWidthDp, fontScale, hasSupportingData)
    val gap = WEATHER_INTERNAL_GAP_DP.dp
    val hourScroll = rememberScrollState()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(tint.copy(alpha = .40f), colors.surfaceContainerHigh)))
                .padding(layout.paddingDp.dp),
            verticalArrangement = Arrangement.spacedBy(layout.spacingDp.dp),
        ) {
            if (split) {
                val heroWidth = ((contentWidthDp - WEATHER_INTERNAL_GAP_DP) * WEATHER_HERO_FRACTION).roundToInt()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeatherHero(
                        weather, layout, heroWidth, fontScale,
                        Modifier.weight(WEATHER_HERO_FRACTION)
                            .background(tint.copy(alpha = .32f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 9.dp, vertical = 8.dp),
                    )
                    WeatherSupport(
                        metrics, hours, source, hourScroll, Modifier.weight(1f - WEATHER_HERO_FRACTION),
                    )
                }
            } else {
                WeatherHero(weather, layout, contentWidthDp, fontScale, Modifier.fillMaxWidth())
                if (hasSupportingData || source != null) WeatherSupport(metrics, hours, source, hourScroll, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun WeatherHero(
    weather: WeatherData,
    layout: WeatherCardLayout,
    widthDp: Int,
    fontScale: Float,
    modifier: Modifier,
) {
    val typography = MaterialTheme.typography
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val location = weather.cityName.takeIf { it.isNotBlank() }
    val condition = stringResource(WeatherCode.getDescriptionRes(weather.weatherCode))
    val temperature = weather.temperatureLabel(weather.temperature)
    val highLow = if (layout.detail != WeatherDetail.NOW && weather.maxTemp.isFinite() && weather.minTemp.isFinite()) {
        stringResource(R.string.weather_max_min,
            weather.temperatureLabel(weather.maxTemp), weather.temperatureLabel(weather.minTemp))
    } else null
    val tempStyle = if (layout.detail == WeatherDetail.NOW || widthDp < 230 || fontScale >= 1.3f)
        typography.headlineSmall else typography.displaySmall

    val weatherIcon: @Composable () -> Unit = {
        Icon(painterResource(WeatherCode.getIconRes(weather.weatherCode, weather.isDay)), null,
            Modifier.size(layout.iconDp.dp), tint = Color.Unspecified)
    }
    if (widthDp >= 254 && fontScale < 1.35f) {
        Row(
            modifier,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            weatherIcon()
            Text(temperature, style = tempStyle, fontWeight = FontWeight.Medium)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (location != null) Text(location, style = typography.titleSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(condition, style = typography.bodySmall, color = secondary)
                if (highLow != null) Text(highLow, style = typography.labelSmall, color = secondary)
            }
        }
    } else {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (location != null) Text(location, style = typography.titleSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                weatherIcon()
                Text(temperature, style = tempStyle, fontWeight = FontWeight.Medium)
            }
            Text(condition, style = typography.bodySmall, color = secondary)
            if (highLow != null) Text(highLow, style = typography.labelSmall, color = secondary)
        }
    }
}

private data class WeatherMetric(val icon: Int, val label: String)

@Composable
private fun weatherMetrics(weather: WeatherData, detail: WeatherDetail): List<WeatherMetric> = listOfNotNull(
    if (weather.apparentAvailable && weather.apparentTemperature.isFinite()) {
        WeatherMetric(R.drawable.ic_weather_thermometer, stringResource(R.string.weather_feels_like, weather.apparentLabel()))
    } else null,
    if (weather.windSpeed.isFinite() && weather.windSpeed >= 0) {
        WeatherMetric(R.drawable.ic_weather_wind, weather.windLabel())
    } else null,
    if (weather.humidity in 0..100) {
        WeatherMetric(R.drawable.ic_weather_humidity, stringResource(R.string.weather_humidity_pill, weather.humidityLabel()))
    } else null,
    if (detail == WeatherDetail.FORECAST && weather.rainChance != null) {
        WeatherMetric(R.drawable.weather_09, stringResource(R.string.weather_chance_pill, weather.rainChance))
    } else null,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeatherSupport(
    metrics: List<WeatherMetric>, hours: List<HourlyWeather>, source: String?, scroll: ScrollState, modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (metrics.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                metrics.forEach { metric ->
                    Row(
                        Modifier.background(colors.surfaceContainerHighest, RoundedCornerShape(12.dp))
                            .padding(horizontal = 7.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(metric.icon), null, Modifier.size(13.dp), tint = colors.onSurfaceVariant)
                        Text(metric.label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        if (hours.isNotEmpty()) WeatherForecastStrip(hours, scroll)
        if (source != null) Text(source, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun WeatherForecastStrip(hours: List<HourlyWeather>, scroll: ScrollState) {
    val colors = MaterialTheme.colorScheme
    val minimumCellDp = 58 * LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .background(colors.surfaceContainer, RoundedCornerShape(13.dp))
            .padding(horizontal = 5.dp, vertical = 5.dp),
    ) {
        val fits = maxWidth.value >= hours.size * minimumCellDp
        Row(
            if (fits) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            hours.forEach { point ->
                Column(
                    (if (fits) Modifier.weight(1f) else Modifier.widthIn(min = 36.dp)).padding(horizontal = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(point.time, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    Icon(painterResource(WeatherCode.getIconRes(point.weatherCode, point.isDay)),
                        stringResource(WeatherCode.getDescriptionRes(point.weatherCode)),
                        Modifier.size(17.dp), tint = Color.Unspecified)
                    Text(if (point.temperature.isFinite()) "${point.temperature.roundToInt()}°" else "—",
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

private fun WeatherData.temperatureLabel(value: Double): String =
    if (value.isFinite()) "${value.roundToInt()}$unit" else "—"

@Composable
private fun WeatherLoadingCard(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(id = R.string.weather_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WeatherErrorCard(
    message: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        onClick = onClick,
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = message,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Text(
                text = stringResource(id = R.string.weather_tap_to_retry),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun WeatherPermissionCard(
    modifier: Modifier = Modifier,
    onGrantClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        onClick = onGrantClick,
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_weather_location),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(id = R.string.weather_location_permission_required),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onGrantClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.height(36.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.weather_enable_location),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            RoundButton(
                icon = Phosphor.X,
                description = stringResource(id = R.string.weather_dismiss_permission),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onDismiss,
            )
        }
    }
}
