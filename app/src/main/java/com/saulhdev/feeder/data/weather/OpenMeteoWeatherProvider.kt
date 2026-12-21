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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class OpenMeteoProvider : WeatherProvider() {

    override suspend fun fetchWeather(
        latitude: Double,
        longitude: Double,
        cityName: String
    ): WeatherData = withContext(Dispatchers.IO) {
        val tempUnitParam =
            if (prefs.weatherUnit.getValue() == "fahrenheit") "&temperature_unit=fahrenheit" else ""
        val unitSymbol = if (prefs.weatherUnit.getValue() == "fahrenheit") "°F" else "°C"
        val url = "https://api.open-meteo.com/v1/forecast?" +
                "latitude=$latitude&longitude=$longitude" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,wind_speed_10m" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min" +
                "&hourly=temperature_2m,weather_code,is_day,precipitation_probability" +
                "&forecast_days=2&wind_speed_unit=kmh&timezone=auto$tempUnitParam"

        val request = Request.Builder()
            .url(url)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Open-Meteo HTTP error: ${response.code}")
            }
            val body = response.body.string()
            val json = JSONObject(body)

            val current = json.getJSONObject("current")
            val temp = current.getDouble("temperature_2m").also { require(it.isFinite()) }
            val apparentTemp = current.optDouble("apparent_temperature", temp)
            val weatherCode = current.optInt("weather_code", 0)
            val humidity = current.optInt("relative_humidity_2m", -1)
            val wind = current.optDouble("wind_speed_10m", -1.0)
            val precipitation = current.optDouble("precipitation", 0.0)
            val isDay = current.optInt("is_day", 1) == 1

            var maxTemp = temp
            var minTemp = temp
            var hasRange = false
            val outlook = mutableListOf<DailyOutlook>()
            json.optJSONObject("daily")?.let { daily ->
                val maxArr = daily.optJSONArray("temperature_2m_max")
                val minArr = daily.optJSONArray("temperature_2m_min")
                val dates = daily.optJSONArray("time")
                val codes = daily.optJSONArray("weather_code")
                for (i in 0 until minOf(3, dates?.length() ?: 0)) {
                    val date = dates?.optString(i).orEmpty()
                    val high = maxArr?.optDouble(i) ?: continue
                    val low = minArr?.optDouble(i) ?: continue
                    if (!high.isFinite() || !low.isFinite() || low > high) continue
                    if (runCatching { java.time.LocalDate.parse(date) }.isFailure) continue
                    if (i == 0) hasRange = true
                    outlook.add(DailyOutlook(date, high, low, codes?.optInt(i, -1)?.takeIf { it >= 0 }))
                }
                if (maxArr != null && maxArr.length() > 0) maxTemp = maxArr.optDouble(0, temp)
                if (minArr != null && minArr.length() > 0) minTemp = minArr.optDouble(0, temp)
            }

            var rainChance: Int? = null
            val hourlyList = mutableListOf<HourlyWeather>()
            if (json.has("hourly")) {
                val hourly = json.getJSONObject("hourly")
                val timeArr = hourly.optJSONArray("time")
                val hTempArr = hourly.optJSONArray("temperature_2m")
                val hCodeArr = hourly.optJSONArray("weather_code")
                val hDayArr = hourly.optJSONArray("is_day")

                if (timeArr != null && hTempArr != null) {
                    val inputFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US)
                    val outputFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
                    val forecastZone = TimeZone.getTimeZone(json.optString("timezone", "UTC"))
                    inputFormat.timeZone = forecastZone
                    outputFormat.timeZone = forecastZone
                    val chance = hourly.optJSONArray("precipitation_probability")
                    val nowMillis = System.currentTimeMillis() - 3600_000

                    var added = 0
                    for (i in 0 until timeArr.length()) {
                        if (added >= 16) break
                        val timeStr = timeArr.getString(i)
                        val date = try {
                            inputFormat.parse(timeStr)
                        } catch (_: Exception) {
                            null
                        }
                        if (date != null && date.time >= nowMillis) {
                            if (rainChance == null && chance != null && !chance.isNull(i)) {
                                rainChance = chance.optInt(i, -1).takeIf { it in 0..100 }
                            }
                            val formattedTime = outputFormat.format(date)
                            val hTemp = hTempArr.optDouble(i).takeIf { it.isFinite() } ?: continue
                            val hCode = hCodeArr?.optInt(i, -1)?.takeIf { it >= 0 } ?: continue
                            val hDay = (hDayArr?.optInt(i, 1) ?: 1) == 1
                            hourlyList.add(
                                HourlyWeather(
                                    time = formattedTime,
                                    temperature = hTemp,
                                    weatherCode = hCode,
                                    isDay = hDay
                                )
                            )
                            added++
                        }
                    }
                }
            }

            WeatherData(
                cityName = cityName,
                temperature = temp,
                apparentTemperature = apparentTemp,
                weatherCode = weatherCode,
                humidity = humidity,
                windSpeed = wind,
                precipitation = precipitation,
                isDay = isDay,
                maxTemp = maxTemp,
                minTemp = minTemp,
                unit = unitSymbol,
                hourly = hourlyList,
                source = "Open-Meteo",
                daily = outlook,
                rangeAvailable = hasRange,
                apparentAvailable = current.optDouble("apparent_temperature").isFinite(),
                rainChance = rainChance,
                providerMillis = runCatching {
                    java.time.LocalDateTime.parse(current.getString("time"))
                        .atZone(java.time.ZoneId.of(json.getString("timezone"))).toInstant().toEpochMilli()
                }.getOrNull()
            )
        }
    }
}
