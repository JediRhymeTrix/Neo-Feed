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

package com.saulhdev.feeder.data.weather

import kotlinx.serialization.Serializable

internal const val OPEN_METEO_ID = "open_meteo"
internal const val OPEN_WEATHER_ID = "open_weather"
internal const val NWS_ID = "nws"
internal const val LEGACY_OPEN_WEATHER_ID = "com.saulhdev.feeder.data.weather.OWMWeatherProvider"

@Serializable
data class WeatherData(
    val cityName: String,
    val temperature: Double,
    val apparentTemperature: Double,
    val weatherCode: Int,
    val humidity: Int,
    /** Canonical wind speed in kilometers per hour. */
    val windSpeed: Double,
    val precipitation: Double,
    val isDay: Boolean,
    val maxTemp: Double,
    val minTemp: Double,
    val unit: String = "°C",
    val hourly: List<HourlyWeather> = emptyList(),
    val lastUpdatedMillis: Long = System.currentTimeMillis(),
    val source: String = "",
    val rainChance: Int? = null,
    val apparentAvailable: Boolean = true
)

@Serializable
data class HourlyWeather(
    val time: String,
    val temperature: Double,
    val weatherCode: Int,
    val isDay: Boolean = true
)

private const val KM_PER_MILE = 1.609344
internal fun milesToKm(value: Double) = value * KM_PER_MILE
internal fun formatWind(kmh: Double, imperial: Boolean): String {
    if (!kmh.isFinite() || kmh < 0) return "—"
    val speed = if (imperial) kmh / KM_PER_MILE else kmh
    return "${kotlin.math.round(speed).toInt()} ${if (imperial) "mph" else "km/h"}"
}
fun WeatherData.windLabel() = formatWind(windSpeed, unit == "°F")
fun WeatherData.humidityLabel() = if (humidity in 0..100) "$humidity%" else "—"
fun WeatherData.precipLabel() = when {
    !precipitation.isFinite() || precipitation < 0 -> rainChance?.let { "$it%" } ?: "—"
    unit == "°F" -> java.lang.String.format(java.util.Locale.getDefault(), "%.2f in", precipitation / 25.4)
    else -> java.lang.String.format(java.util.Locale.getDefault(), "%.1f mm", precipitation)
}
fun WeatherData.apparentLabel() =
    if (apparentAvailable) "${kotlin.math.round(apparentTemperature).toInt()}$unit" else "—"


sealed interface WeatherState {
    data object Idle : WeatherState
    data object Loading : WeatherState
    data class Success(val weather: WeatherData) : WeatherState
    data class Error(val message: String) : WeatherState
    data object LocationPermissionRequired : WeatherState
}
