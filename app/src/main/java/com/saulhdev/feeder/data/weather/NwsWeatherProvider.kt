package com.saulhdev.feeder.data.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONObject
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Keyless, U.S. coverage only. Values are modeled hourly forecasts, not observations. */
class NwsWeatherProvider : WeatherProvider() {
    private fun getJson(url: String): JSONObject {
        val endpoint = url.toHttpUrlOrNull()
        check(endpoint != null && endpoint.scheme == "https" && endpoint.host == "api.weather.gov" && endpoint.port == 443) {
            "Unexpected National Weather Service endpoint."
        }
        val request = Request.Builder().url(requireNotNull(endpoint))
            .header("User-Agent", "Neo-Feed Weather (+https://github.com/NeoApplications/Neo-Feed)")
            .header("Accept", "application/geo+json")
            .build()
        return client.newCall(request).execute().use { response ->
            check(response.isSuccessful) {
                if (response.code == 404) "The National Weather Service does not cover this location."
                else "National Weather Service unavailable (HTTP ${response.code})."
            }
            JSONObject(response.body.string())
        }
    }

    override suspend fun fetchWeather(latitude: Double, longitude: Double, cityName: String): WeatherData =
        withContext(Dispatchers.IO) {
            val point = String.format(Locale.ROOT, "%.4f,%.4f", latitude, longitude)
            val url = "https://api.weather.gov/".toHttpUrl().newBuilder()
                .addPathSegment("points").addPathSegment(point).build().toString()
            val properties = getJson(url).getJSONObject("properties")
            val periods = getJson(properties.getString("forecastHourly"))
                .getJSONObject("properties").getJSONArray("periods")
            check(periods.length() > 0) { "No hourly forecast is available." }
            val fahrenheit = prefs.weatherUnit.getValue() == "fahrenheit"
            fun temp(item: JSONObject): Double {
                val n = item.getDouble("temperature")
                val reportsF = item.optString("temperatureUnit", "F") == "F"
                return when {
                    reportsF && !fahrenheit -> (n - 32.0) * 5.0 / 9.0
                    !reportsF && fahrenheit -> n * 9.0 / 5.0 + 32.0
                    else -> n
                }
            }
            val first = periods.getJSONObject(0)
            val nextDay = (0 until minOf(periods.length(), 24)).map { periods.getJSONObject(it) }
            val city = properties.optJSONObject("relativeLocation")?.optJSONObject("properties")
                ?.optString("city").orEmpty()
            val hhmm = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
            val wind = nwsWindKmh(first.optString("windSpeed"))
            val hourly = nextDay.take(12).mapNotNull { item ->
                val time = runCatching { OffsetDateTime.parse(item.getString("startTime")).format(hhmm) }.getOrNull()
                    ?: return@mapNotNull null
                HourlyWeather(time, temp(item), nwsCondition(item.optString("shortForecast")), item.optBoolean("isDaytime", true))
            }
            val samples = (0 until periods.length()).mapNotNull { index ->
                runCatching {
                    val item = periods.getJSONObject(index)
                    OffsetDateTime.parse(item.getString("startTime")).toLocalDateTime() to temp(item)
                }.getOrNull()
            }
            WeatherData(
                cityName = cityName.ifBlank { city },
                temperature = temp(first),
                apparentTemperature = temp(first),
                weatherCode = nwsCondition(first.optString("shortForecast")),
                humidity = first.optJSONObject("relativeHumidity")?.optInt("value", -1) ?: -1,
                windSpeed = wind,
                precipitation = -1.0,
                isDay = first.optBoolean("isDaytime", true),
                maxTemp = nextDay.maxOf(::temp),
                minTemp = nextDay.minOf(::temp),
                unit = if (fahrenheit) "°F" else "°C",
                hourly = hourly,
                daily = dailyRanges(samples, 1),
                source = "NWS · hourly forecast",
                providerMillis = runCatching {
                    OffsetDateTime.parse(first.getString("startTime")).toInstant().toEpochMilli()
                }.getOrNull(),
                rainChance = first.optJSONObject("probabilityOfPrecipitation")
                    ?.optInt("value", -1)?.takeIf { it in 0..100 },
                apparentAvailable = false,
            )
        }
}

private val nwsWindNumbers = Regex("""\d+(?:\.\d+)?""")
internal fun nwsWindKmh(text: String): Double {
    if (text.equals("calm", ignoreCase = true)) return 0.0
    val speeds = nwsWindNumbers.findAll(text).mapNotNull { it.value.toDoubleOrNull() }.take(2).toList()
    if (speeds.isEmpty()) return -1.0
    return when {
        text.contains("mph", true) -> milesToKm(speeds.average())
        text.contains("km/h", true) -> speeds.average()
        else -> -1.0
    }
}

private fun nwsCondition(description: String): Int {
    val d = description.lowercase(Locale.ROOT)
    return when {
        "thunder" in d -> 95
        "freezing rain" in d || "sleet" in d -> 66
        "snow" in d -> 71
        "rain" in d || "shower" in d -> 61
        "drizzle" in d -> 51
        "fog" in d || "mist" in d -> 45
        "partly" in d || "mostly sunny" in d || "mostly clear" in d -> 2
        "cloud" in d || "overcast" in d -> 3
        "clear" in d || "sunny" in d -> 0
        else -> 2
    }
}
