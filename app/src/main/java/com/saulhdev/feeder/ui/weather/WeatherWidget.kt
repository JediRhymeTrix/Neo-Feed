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
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Box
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
                WeatherSuccessCard(
                    weather = state.weather,
                    layout = weatherCardLayout("auto", "auto", tier),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeatherSuccessCard(
    weather: WeatherData,
    layout: WeatherCardLayout,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (weather.isDay) colors.primaryContainer else colors.tertiaryContainer
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(tint.copy(alpha = .38f), colors.surfaceContainerHigh)))
                .padding(layout.paddingDp.dp),
            verticalArrangement = Arrangement.spacedBy(layout.spacingDp.dp),
        ) {
            if (layout.detail == WeatherDetail.NOW || LocalDensity.current.fontScale >= 1.5f) {
                Text(weather.cityName, style = MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (layout.detail != WeatherDetail.NOW) WeatherTemperatureRange(weather)
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(weather.cityName, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    WeatherTemperatureRange(weather)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(WeatherCode.getIconRes(weather.weatherCode, weather.isDay)), null,
                    Modifier.size(layout.iconDp.dp), tint = Color.Unspecified)
                Column(Modifier.weight(1f)) {
                    Text("${weather.temperature.roundToInt()}${weather.unit}",
                        style = if (layout.detail == WeatherDetail.NOW) MaterialTheme.typography.headlineSmall
                            else MaterialTheme.typography.displaySmall)
                    Text(stringResource(WeatherCode.getDescriptionRes(weather.weatherCode)),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            if (layout.detail != WeatherDetail.NOW) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (weather.apparentAvailable) WeatherPill(stringResource(R.string.weather_feels_like, weather.apparentLabel()))
                    WeatherPill(weather.windLabel())
                    WeatherPill(stringResource(R.string.weather_humidity_pill, weather.humidityLabel()))
                    if (layout.detail == WeatherDetail.FORECAST) {
                        weather.rainChance?.let { WeatherPill(stringResource(R.string.weather_chance_pill, it)) }
                    }
                }
            }
            if (layout.detail == WeatherDetail.FORECAST && weather.hourly.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    weather.hourly.take(6).forEach { point ->
                        Column(
                            Modifier.background(colors.surfaceContainer, RoundedCornerShape(16.dp)).padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(point.time, style = MaterialTheme.typography.labelSmall)
                            Icon(painterResource(WeatherCode.getIconRes(point.weatherCode, point.isDay)), null,
                                Modifier.size(18.dp), tint = Color.Unspecified)
                            Text("${point.temperature.roundToInt()}°", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            if (layout.detail == WeatherDetail.FORECAST && weather.source.isNotEmpty()) Text(weather.source,
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun WeatherTemperatureRange(weather: WeatherData) {
    Text("${weather.maxTemp.roundToInt()}° / ${weather.minTemp.roundToInt()}°",
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun WeatherPill(label: String) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.background(colors.surfaceContainerHighest, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    }
}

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
