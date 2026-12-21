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
    if (manual) return true // FeedRefresh already coalesces gestures and in-flight requests.
    if (attempt > 0 && now - attempt in 0 until 300_000L) return false
    return !hasWeather || now - success !in 0 until 3_600_000L
}

class WeatherRepository(
    private val prefs: FeedPreferences,
    private val locationHelper: LocationHelper,
    private val openMeteoProvider: OpenMeteoProvider,
    private val owmWeatherProvider: OWMWeatherProvider,
    private val nwsWeatherProvider: NwsWeatherProvider,
    private val timeMillis: () -> Long = System::currentTimeMillis,
) {
    private val scope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val _weatherState = MutableStateFlow<WeatherState>(WeatherState.Idle)
    val weatherState: StateFlow<WeatherState> = _weatherState.asStateFlow()

    private val mutex = Mutex()
    @Volatile private var lastFetchTime = 0L
    @Volatile private var lastFailureTime = 0L
    private var identity = configuration()
    private var lastGood: WeatherState.Success? = null
    private val generation = java.util.concurrent.atomic.AtomicLong()

    internal fun nextCheck(): Long {
        val now = timeMillis()
        val deadline = maxOf(lastFailureTime + 300_000L, lastFetchTime + 3_600_000L)
        return (deadline - now).takeIf { it in 1..3_600_000L } ?: 3_600_000L
    }

    private val sharedPrefs =
        prefs.context.getSharedPreferences("weather_cache_v2", Context.MODE_PRIVATE)
    private val jsonSerializer = Json { ignoreUnknownKeys = true }

    private fun getActiveProvider(selected: String): WeatherProvider {
        return when (selected) {
            OPEN_WEATHER_ID, LEGACY_OPEN_WEATHER_ID -> owmWeatherProvider
            NWS_ID -> nwsWeatherProvider
            else -> openMeteoProvider
        }
    }

    private fun configuration() = WeatherConfig(
        prefs.weatherProvider.getValue(), prefs.weatherProvider.getValue2(),
        prefs.weatherUnit.getValue(), prefs.weatherCity.getValue().trim(), prefs.owmWeatherApiKey.getValue(),
    )

    init {
        loadCachedWeather()

        val initial = identity
        scope.launch {
            var previous = initial
            combine(
                prefs.weatherProvider.get(), prefs.weatherProvider.get2(), prefs.weatherUnit.get(),
                prefs.weatherCity.get(), prefs.owmWeatherApiKey.get()
            ) { enabled, provider, unit, city, key ->
                WeatherConfig(enabled, provider, unit, city.trim(), key)
            }.distinctUntilChanged().collect { config ->
                if (config == previous || config != configuration()) return@collect
                val reenabled = !previous.enabled && config.enabled
                previous = config
                generation.incrementAndGet()
                if (!config.enabled) _weatherState.value = WeatherState.Idle
                else refreshWeather(manual = reenabled)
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
                lastGood = WeatherState.Success(cached.copy(
                    providerId = identity.provider, fetchedMillis = lastFetchTime, cached = true,
                    lastUpdatedMillis = cached.lastUpdatedMillis.takeIf { it > 0 } ?: lastFetchTime,
                    previousLocation = currentCity.isEmpty(),
                ))
                _weatherState.value = requireNotNull(lastGood)
            }
        } catch (e: Exception) {
            Log.w("WeatherRepository", "Invalid weather snapshot")
        }
    }

    private fun saveCachedWeather(weatherData: WeatherData, fetchTime: Long, config: WeatherConfig) {
        try {
            val json = jsonSerializer.encodeToString(weatherData)
            sharedPrefs.edit()
                .putLong("last_fetch_time", fetchTime)
                .putString("cached_weather", json)
                .putString("cached_city", config.city)
                .putString("provider", config.provider)
                .putString("unit", config.unit)
                .apply()
        } catch (e: Exception) {
            Log.e("WeatherRepository", "Failed to save cached weather", e)
        }
    }


    private data class WeatherConfig(
        val enabled: Boolean,
        val provider: String,
        val unit: String,
        val city: String,
        val apiKey: String
    )

    internal suspend fun syncBackground() = kotlinx.coroutines.withContext(Dispatchers.IO) {
        load(background = true, manual = false)
    }

    fun refreshWeather(force: Boolean = false, manual: Boolean = false) = scope.launch {
        load(background = false, manual = manual || force)
    }

    private suspend fun load(background: Boolean, manual: Boolean) {
        val request = configuration()
        val revision = generation.get()
        mutex.withLock {
            if (request != configuration() || revision != generation.get()) return@withLock
            if (!request.enabled) {
                _weatherState.value = WeatherState.Idle
                return@withLock
            }
            val customCity = request.city
            if (request != identity) {
                identity = request
                lastFailureTime = 0L
                lastFetchTime = 0L
                lastGood = null
                _weatherState.value = WeatherState.Idle
            }
            if (customCity.isEmpty() && !locationHelper.hasLocationPermission()) {
                _weatherState.value = WeatherState.LocationPermissionRequired
                return@withLock
            }
            val previous = lastGood
            if (previous != null && _weatherState.value !is WeatherState.Success) _weatherState.value = previous
            val now = timeMillis()
            if (!weatherDue(now, lastFailureTime, lastFetchTime, previous != null, manual)) {
                if (_weatherState.value == WeatherState.Idle)
                    _weatherState.value = WeatherState.Error(prefs.context.getString(R.string.weather_error))
                return@withLock
            }
            val activeProvider = getActiveProvider(request.provider)
            fun current() = revision == generation.get() && request == configuration() &&
                (customCity.isNotEmpty() || locationHelper.hasLocationPermission())
            fun failed(message: String) {
                if (!current()) return
                lastFailureTime = timeMillis()
                _weatherState.value = previous?.let {
                    WeatherState.Success(it.weather.copy(cached = true, failure = message))
                } ?: WeatherState.Error("Never updated · $message")
            }
            if (activeProvider === owmWeatherProvider &&
                com.saulhdev.feeder.utils.Utilities.getOWMApiKey(prefs).isBlank()) {
                failed(prefs.context.getString(R.string.weather_error))
                return@withLock
            }
            if (previous == null) _weatherState.value = WeatherState.Loading
            if (!current()) return@withLock

            try {
                val lat: Double
                val lon: Double
                val resolvedCityName: String
                var fixMillis = 0L

                val saved = previous?.weather
                val usePrevious = background && customCity.isEmpty()
                if (usePrevious) {
                    // No location API or background permission. Never refresh a stale point
                    // indefinitely, or advance its age when a new forecast arrives.
                    if (saved?.latitude == null || saved.longitude == null ||
                        now - saved.locationTime !in 0 until 86_400_000L || !locationHelper.isLocationEnabled()) {
                        // A missing background fix must not throttle the next foreground fix.
                        _weatherState.value = previous?.let {
                            WeatherState.Success(it.weather.copy(cached = true, failure = "Open the feed to update location"))
                        } ?: WeatherState.Error("Open the feed to update location or set a city")
                        return@withLock
                    }
                    lat = saved.latitude
                    lon = saved.longitude
                    resolvedCityName = saved.cityName
                } else if (customCity.isNotEmpty() && saved?.latitude != null && saved.longitude != null) {
                    // Reuse the city resolution for this exact preference identity.
                    lat = saved.latitude
                    lon = saved.longitude
                    resolvedCityName = saved.cityName
                } else if (customCity.isNotEmpty()) {
                    val geo = activeProvider.getCoordinatesForCity(customCity)
                    if (geo != null) {
                        lat = geo.latitude
                        lon = geo.longitude
                        resolvedCityName = geo.name
                    } else {
                        failed("City not found. Check the city name.")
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
                        fixMillis = resolvedLoc.fixMillis
                    } else {
                        failed(
                            prefs.context.getString(R.string.weather_error)
                        )
                        return@withLock
                    }
                }

                if (!current()) return@withLock
                val response = activeProvider.fetchWeather(
                    latitude = lat,
                    longitude = lon,
                    cityName = resolvedCityName
                )

                if (!current()) return@withLock
                require(response.temperature.isFinite())
                val completed = timeMillis()
                val snapshot = response.copy(
                    providerId = request.provider,
                    latitude = kotlin.math.round(lat * 100) / 100,
                    longitude = kotlin.math.round(lon * 100) / 100,
                    locationTime = when {
                        usePrevious -> requireNotNull(saved).locationTime
                        customCity.isEmpty() -> fixMillis
                        else -> 0L
                    },
                    previousLocation = usePrevious,
                )
                val weatherData = snapshot.copy(
                    fetchedMillis = completed,
                    lastUpdatedMillis = if (saved != null && saved.reading() == snapshot.reading())
                        saved.lastUpdatedMillis else completed,
                )
                lastFetchTime = completed
                lastFailureTime = 0L
                saveCachedWeather(weatherData, lastFetchTime, request)
                lastGood = WeatherState.Success(weatherData)
                _weatherState.value = requireNotNull(lastGood)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                // Exception messages from network libraries can contain a request URL.
                Log.w("WeatherRepository", "Weather request failed: ${e.javaClass.simpleName}")
                failed(
                    when (e) {
                        is java.io.IOException -> "Network error. Check your connection."
                        else -> prefs.context.getString(R.string.weather_error)
                    }
                )
            }
        }
    }
}


// Transport bookkeeping, cache restoration and location age are not forecast changes.
private fun WeatherData.reading() = copy(
    lastUpdatedMillis = 0, fetchedMillis = 0, cached = false, failure = null,
    locationTime = 0, previousLocation = false,
)
