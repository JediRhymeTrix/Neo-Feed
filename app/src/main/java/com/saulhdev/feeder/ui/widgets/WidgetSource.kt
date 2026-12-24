package com.saulhdev.feeder.ui.widgets

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.saulhdev.feeder.data.weather.*
import com.saulhdev.feeder.data.widgets.*
import com.saulhdev.feeder.utils.extensions.safeStartActivity
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class WidgetSource(val label: String, val url: String)

internal fun localStamp(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    DateTimeFormatter.ofPattern("MMM d, yyyy · HH:mm:ss z", Locale.getDefault())
        .withZone(zone).format(Instant.ofEpochMilli(millis))

// Before city resolution there is no honest location-specific forecast URL.
internal fun providerHome(id: String) = when (id) {
    OPEN_WEATHER_ID, LEGACY_OPEN_WEATHER_ID -> WidgetSource("OpenWeather website", "https://openweathermap.org/")
    NWS_ID -> WidgetSource("National Weather Service website", "https://www.weather.gov/")
    else -> WidgetSource("Open-Meteo website", "https://open-meteo.com/")
}

internal fun WeatherData.forecastSource() =
    forecastSource(providerId, latitude, longitude, weatherCityId, unit, source.takeIf { it.isNotBlank() })

internal fun forecastSource(providerId: String, latitude: Double?, longitude: Double?,
    weatherCityId: Long? = null, unit: String = "°C", providerLabel: String? = null): WidgetSource? {
    if (providerId == OPEN_WEATHER_ID || providerId == LEGACY_OPEN_WEATHER_ID)
        weatherCityId?.takeIf { it > 0 }?.let {
            return WidgetSource(providerLabel ?: "OpenWeather", "https://openweathermap.org/city/$it")
        }
    val lat = latitude?.takeIf { it in -90.0..90.0 } ?: return null
    val lon = longitude?.takeIf { it in -180.0..180.0 } ?: return null
    if (providerId == NWS_ID) return WidgetSource(providerLabel ?: "National Weather Service",
        "https://forecast.weather.gov/MapClick.php?lat=$lat&lon=$lon")
    return WidgetSource(if (providerId == OPEN_METEO_ID) (providerLabel ?: "Open-Meteo") else "Forecast via Open-Meteo",
        "https://open-meteo.com/en/docs#latitude=$lat&longitude=$lon&hourly=temperature_2m,precipitation_probability&timezone=auto" +
            if (unit == "°F") "&temperature_unit=fahrenheit" else "")
}

// Twelve Data uses instrument IDs, not symbol-only links. Never guess an ID or send a key.
private val instruments = mapOf(
    "AAPL" to "861640/stock/nasdaq/aapl", "NVDA" to "543571/stock/nasdaq/nvda",
    "MSFT" to "194626/stock/nasdaq/msft", "GOOGL" to "636104/stock/nasdaq/googl",
    "AMZN" to "816951/stock/nasdaq/amzn", "SPY" to "568728/etf/nyse/spy",
)

internal fun quoteSource(symbol: String, provider: String): WidgetSource? {
    if (!STOCK_SYMBOL_PATTERN.matches(symbol)) return null
    if (provider == STOCK_PROVIDER_TWELVE_DATA) instruments[symbol]?.let {
        return WidgetSource("Twelve Data · $symbol", "https://twelvedata.com/markets/$it")
    }
    return WidgetSource("Yahoo Finance · $symbol", "https://finance.yahoo.com/quote/$symbol/")
}

internal fun sportsSource(game: NflGame?, team: String): WidgetSource? {
    game?.espn?.takeIf { it.matches(Regex("[0-9]{9}")) }?.let {
        return WidgetSource("ESPN game", "https://www.espn.com/nfl/game/_/gameId/$it")
    }
    val code = game?.home ?: team
    val slug = when (code) {
        "LA" -> "lar"
        "WAS" -> "wsh"
        in MicroTeams -> code.lowercase(Locale.ROOT)
        else -> return null
    }
    return WidgetSource("ESPN · $code schedule", "https://www.espn.com/nfl/team/schedule/_/name/$slug")
}

private val MicroTeams = "ARI ATL BAL BUF CAR CHI CIN CLE DAL DEN DET GB HOU IND JAX KC LAC LAR LV MIA MIN NE NO NYG NYJ PHI PIT SEA SF TB TEN WSH".split(" ")

@Composable
internal fun WidgetUpdate(updated: Long, fetched: Long, source: WidgetSource?, status: String? = null,
    provider: String? = null, localArt: Boolean = false) {
    val context = LocalContext.current
    val style = MaterialTheme.typography.labelMedium
    WidgetTimestamps(updated, fetched, style, localArt)
    provider?.let { Text(it, style = style) }
    status?.let { Text(it, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    if (source == null) Text("Source link unavailable", style = style)
    else TextButton(onClick = { source.open(context) }) { Text(source.label) }
}

@Composable
internal fun WidgetTimestamps(updated: Long, fetched: Long, style: androidx.compose.ui.text.TextStyle,
    localArt: Boolean = false) {
    Text(when {
        updated <= 0 -> "Never updated"
        localArt -> "Artwork generated · " + localStamp(updated)
        else -> "Last updated · " + localStamp(updated)
    }, style = style)
    if (fetched > 0 && fetched != updated) Text("Last successful check · " + localStamp(fetched), style = style)
}

internal fun WidgetSource.open(context: Context) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    if (intent.resolveActivity(context.packageManager) == null || !context.safeStartActivity(intent)) {
        Toast.makeText(context, "No browser available", Toast.LENGTH_SHORT).show()
    }
}
