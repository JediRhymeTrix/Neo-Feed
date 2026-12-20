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

import android.content.Context
import android.util.Log
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.content.FeedPreferences
import com.saulhdev.feeder.utils.LocationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

internal fun weatherDue(now: Long, attempt: Long, success: Long, hasWeather: Boolean, manual: Boolean): Boolean {
    // A manual gesture can skip the hour cache but never the five-minute provider cooldown.
    val recent = maxOf(attempt, success)
    if (recent > 0 && now - recent in 0 until 300_000L) return false
    return manual || !hasWeather || now - success !in 0 until 3_600_000L
}

class WeatherRepository(
    private val prefs: FeedPreferences,
    private val locationHelper: LocationHelper,
    private val openMeteoProvider: OpenMeteoProvider,
    private val owmWeatherProvider: OWMWeatherProvider,
    private val nwsWeatherProvider: NwsWeatherProvider
) {
    private val scope = CoroutineScope(Dispatchers.IO)
    private val _weatherState = MutableStateFlow<WeatherState>(WeatherState.Idle)
    val weatherState: StateFlow<WeatherState> = _weatherState.asStateFlow()

    private val mutex = Mutex()
    private var lastFetchTime = 0L

    private val sharedPrefs =
        prefs.context.getSharedPreferences("weather_cache_v2", Context.MODE_PRIVATE)
    private val jsonSerializer = Json { ignoreUnknownKeys = true }

    fun getActiveProvider(): WeatherProvider {
        val selected = prefs.weatherProvider.getValue2()
        return when (selected) {
            OPEN_WEATHER_ID, LEGACY_OPEN_WEATHER_ID -> owmWeatherProvider
            NWS_ID -> nwsWeatherProvider
            else -> openMeteoProvider
        }
    }

    private var isInitialEmission = true

    init {
        loadCachedWeather()

        scope.launch {
            combine(
                prefs.weatherProvider.get(),
                prefs.weatherProvider.get2(),
                prefs.weatherUnit.get(),
                prefs.weatherCity.get(),
                prefs.owmWeatherApiKey.get()
            ) { enabled, provider, unit, city, apiKey ->
                WeatherConfig(enabled, provider, unit, city, apiKey)
            }
                .distinctUntilChanged()
                .collect { config ->
                    if (isInitialEmission) {
                        isInitialEmission = false
                        if (!config.enabled) {
                            _weatherState.value = WeatherState.Idle
                        }
                    } else {
                        if (config.enabled) {
                            refreshWeather(force = true)
                        } else {
                            _weatherState.value = WeatherState.Idle
                        }
                    }
                }
        }
    }

    private fun loadCachedWeather() {
        if (!prefs.weatherProvider.getValue()) return
        val currentCity = prefs.weatherCity.getValue().trim()
        if (currentCity.isEmpty() && !locationHelper.hasLocationPermission()) {
            _weatherState.value = WeatherState.LocationPermissionRequired
            return
        }

        try {
            val cachedCity = sharedPrefs.getString("cached_city", null)
            if (cachedCity != currentCity ||
                sharedPrefs.getString("provider", null) != prefs.weatherProvider.getValue2() ||
                sharedPrefs.getString("unit", null) != prefs.weatherUnit.getValue()
            ) {
                return
            }

            lastFetchTime = sharedPrefs.getLong("last_fetch_time", 0L)
            val json = sharedPrefs.getString("cached_weather", null)
            if (!json.isNullOrEmpty()) {
                val cached = jsonSerializer.decodeFromString<WeatherData>(json)
                _weatherState.value = WeatherState.Success(cached)
            }
        } catch (e: Exception) {
            Log.e("WeatherRepository", "Failed to restore cached weather", e)
        }
    }

    private fun saveCachedWeather(weatherData: WeatherData, fetchTime: Long, cityKey: String) {
        try {
            val json = jsonSerializer.encodeToString(weatherData)
            sharedPrefs.edit()
                .putLong("last_fetch_time", fetchTime)
                .putString("cached_weather", json)
                .putString("cached_city", cityKey)
                .putString("provider", prefs.weatherProvider.getValue2())
                .putString("unit", prefs.weatherUnit.getValue())
                .apply()
        } catch (e: Exception) {
            Log.e("WeatherRepository", "Failed to save cached weather", e)
        }
    }

    private var lastFetchAttemptTime = 0L

    private data class WeatherConfig(
        val enabled: Boolean,
        val provider: String,
        val unit: String,
        val city: String,
        val apiKey: String
    )

    fun refreshWeather(force: Boolean = false, manual: Boolean = false) {
        if (!prefs.weatherProvider.getValue()) {
            _weatherState.value = WeatherState.Idle
            return
        }

        val customCity = prefs.weatherCity.getValue().trim()
        if (customCity.isEmpty() && !locationHelper.hasLocationPermission()) {
            _weatherState.value = WeatherState.LocationPermissionRequired
            return
        }

        scope.launch {
            mutex.withLock {
                if (!prefs.weatherProvider.getValue() || prefs.weatherCity.getValue().trim() != customCity) return@withLock
                if (customCity.isEmpty() && !locationHelper.hasLocationPermission()) {
                    _weatherState.value = WeatherState.LocationPermissionRequired
                    return@withLock
                }
                val currentNow = System.currentTimeMillis()
                val previous = if (force) null else _weatherState.value as? WeatherState.Success
                if (!force && !weatherDue(currentNow, lastFetchAttemptTime, lastFetchTime, previous != null, manual))
                    return@withLock

                val requestProvider = prefs.weatherProvider.getValue2()
                val requestUnit = prefs.weatherUnit.getValue()
                val requestKey = prefs.owmWeatherApiKey.getValue()
                if (manual && getActiveProvider() === owmWeatherProvider &&
                    com.saulhdev.feeder.utils.Utilities.getOWMApiKey(prefs).isBlank()) return@withLock
                lastFetchAttemptTime = currentNow
                fun current() = prefs.weatherProvider.getValue() &&
                    requestProvider == prefs.weatherProvider.getValue2() && requestUnit == prefs.weatherUnit.getValue() &&
                    requestKey == prefs.owmWeatherApiKey.getValue() && customCity == prefs.weatherCity.getValue().trim() &&
                    (customCity.isNotEmpty() || locationHelper.hasLocationPermission())
                fun failed(message: String) {
                    if (current()) _weatherState.value = previous ?: WeatherState.Error(message)
                }

                if (force || _weatherState.value !is WeatherState.Success) {
                    _weatherState.value = WeatherState.Loading
                }

                try {
                    val activeProvider = getActiveProvider()

                    val lat: Double
                    val lon: Double
                    val resolvedCityName: String

                    if (customCity.isNotEmpty()) {
                        val geo = activeProvider.getCoordinatesForCity(customCity)
                        if (geo != null) {
                            lat = geo.latitude
                            lon = geo.longitude
                            resolvedCityName = geo.name
                        } else {
                            failed(
                                prefs.context.getString(R.string.weather_error)
                            )
                            return@withLock
                        }
                    } else {
                        if (!locationHelper.hasLocationPermission()) {
                            _weatherState.value = WeatherState.LocationPermissionRequired
                            return@withLock
                        }

                        if (!locationHelper.isLocationEnabled()) {
                            failed(
                                prefs.context.getString(R.string.weather_location_disabled)
                            )
                            return@withLock
                        }

                        val resolvedLoc = locationHelper.getCurrentOrLastLocation()
                        if (resolvedLoc != null) {
                            lat = resolvedLoc.latitude
                            lon = resolvedLoc.longitude
                            resolvedCityName = resolvedLoc.cityName
                        } else {
                            failed(
                                prefs.context.getString(R.string.weather_error)
                            )
                            return@withLock
                        }
                    }

                    if (!current()) return@withLock
                    val weatherData = activeProvider.fetchWeather(
                        latitude = lat,
                        longitude = lon,
                        cityName = resolvedCityName
                    )

                    if (!current()) return@withLock
                    lastFetchTime = System.currentTimeMillis()
                    _weatherState.value = WeatherState.Success(weatherData)
                    saveCachedWeather(weatherData, lastFetchTime, customCity)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    // Exception messages from network libraries can contain a request URL.
                    Log.w("WeatherRepository", "Weather request failed: ${e.javaClass.simpleName}")
                    failed(
                        if (e is IllegalStateException) e.message ?: prefs.context.getString(R.string.weather_error)
                        else prefs.context.getString(R.string.weather_error)
                    )
                }
            }
        }
    }
}
