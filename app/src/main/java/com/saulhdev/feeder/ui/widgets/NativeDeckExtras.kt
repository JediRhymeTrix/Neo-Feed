package com.saulhdev.feeder.ui.widgets

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.core.os.ConfigurationCompat
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.weather.HourlyWeather
import com.saulhdev.feeder.data.weather.WeatherCode
import com.saulhdev.feeder.data.weather.WeatherData
import com.saulhdev.feeder.data.weather.apparentLabel
import com.saulhdev.feeder.data.weather.humidityLabel
import com.saulhdev.feeder.data.weather.precipLabel
import com.saulhdev.feeder.data.weather.windLabel
import com.saulhdev.feeder.ui.weather.WeatherDetail
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Optional siblings, never included in natural deck measurements. Candidate content is
 * measured before attachment; nothing is clipped or inflated to occupy empty space.
 */
internal class NativeDeckExtras(
    private val weatherHost: LinearLayout,
    private val trackersHost: LinearLayout,
    private val onWeather: () -> Unit,
    private val onTracker: (MicroTile, View) -> Unit,
) {
    private val context get() = weatherHost.context
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
    private data class Paint(
        val palette: ColorScheme, val fontScale: Float, val locale: Locale, val zone: ZoneId, val density: Float,
    )
    private data class WeatherPlan(
        val weather: WeatherData, val detail: WeatherDetail, val width: Int, val budget: Int, val paint: Paint,
    )
    private data class TrackersPlan(val tiles: List<MicroTile>, val width: Int, val budget: Int, val paint: Paint)
    private var weatherPlan: WeatherPlan? = null
    private var trackersPlan: TrackersPlan? = null

    fun update(
        expansion: WideDeckExpansion,
        weather: WeatherData?,
        detail: WeatherDetail,
        trackers: List<MicroTile>,
        weatherWidth: Int,
        trackersWidth: Int,
        palette: ColorScheme,
        fontScale: Float,
    ) {
        val paint = Paint(
            palette, fontScale,
            ConfigurationCompat.getLocales(context.resources.configuration)[0] ?: Locale.getDefault(),
            ZoneId.systemDefault(), context.resources.displayMetrics.density,
        )
        val nextWeather = if (weather != null && weatherWidth > 0 && expansion.weatherExtraDp > 0)
            WeatherPlan(weather, detail, weatherWidth, dp(expansion.weatherExtraDp), paint) else null
        val nextTrackers = if (trackers.isNotEmpty() && trackersWidth > 0 && expansion.trackersExtraDp > 0)
            TrackersPlan(trackers, trackersWidth, dp(expansion.trackersExtraDp), paint) else null
        if (weatherPlan != nextWeather) {
            weatherPlan = nextWeather
            weatherHost.removeAllViews()
            nextWeather?.let(::renderWeather)
            weatherHost.visibility = if (weatherHost.childCount != 0) View.VISIBLE else View.GONE
        }
        if (trackersPlan != nextTrackers) {
            trackersPlan = nextTrackers
            trackersHost.removeAllViews()
            nextTrackers?.let(::renderTrackers)
            trackersHost.visibility = if (trackersHost.childCount != 0) View.VISIBLE else View.GONE
        }
    }

    private fun renderWeather(plan: WeatherPlan) {
        val (weather, detail, width, budget, paint) = plan
        val facts = buildList {
            if (detail == WeatherDetail.NOW) {
                if (weather.apparentAvailable && weather.apparentTemperature.isFinite())
                    add(context.getString(R.string.weather_feels_like, weather.apparentLabel()))
                if (weather.windSpeed.isFinite() && weather.windSpeed >= 0) add(weather.windLabel())
                if (weather.humidity in 0..100)
                    add(context.getString(R.string.weather_humidity_pill, weather.humidityLabel()))
            }
            if (detail != WeatherDetail.FORECAST) {
                weather.rainChance?.takeIf { it in 0..100 }?.let {
                    add(context.getString(R.string.weather_chance_pill, it))
                }
            }
            if (weather.precipitation.isFinite() && weather.precipitation > 0)
                add(context.getString(R.string.deck_weather_precip_amount, weather.precipLabel()))
        }
        val hours = weather.hourly.drop(if (detail == WeatherDetail.FORECAST) 6 else 0)
            .filter { it.time.isNotBlank() && it.temperature.isFinite() }.take(4)
        if (facts.isEmpty() && hours.isEmpty()) return

        val options = listOf(facts to hours, emptyList<String>() to hours, facts to emptyList(),
            facts.take(2) to emptyList()).distinct()
        for ((factsToShow, hoursToShow) in options) {
            if (factsToShow.isEmpty() && hoursToShow.isEmpty()) continue
            val panel = panel(paint).apply {
                if (factsToShow.isNotEmpty()) addView(text(factsToShow.joinToString(" · "), paint))
                if (hoursToShow.isNotEmpty()) {
                    val section = context.getString(if (detail == WeatherDetail.FORECAST) R.string.deck_weather_later
                        else R.string.deck_weather_next)
                    addView(text(section, paint, true))
                    addView(text(hoursToShow.joinToString(" · ") { it.display(paint.locale, weather.unit) }, paint))
                }
                setOnClickListener { onWeather() }
            }
            if (attachIfFits(weatherHost, panel, width, budget) != null) break
        }
    }

    private fun renderTrackers(plan: TrackersPlan) {
        val (tiles, width, budget, paint) = plan
        var remaining = budget
        for (tile in tiles) {
            val entry = when (val details = tile.details) {
                is MicroTileDetails.Stock -> {
                    val quote = details.quote ?: continue
                    val metrics = listOfNotNull(
                        quote.open?.metric(R.string.deck_tracker_open, quote.currency, paint.locale),
                        quote.high?.metric(R.string.deck_tracker_high, quote.currency, paint.locale),
                        quote.low?.metric(R.string.deck_tracker_low, quote.currency, paint.locale),
                    )
                    if (metrics.isEmpty()) continue
                    tile.title to metrics.joinToString(" · ")
                }
                is MicroTileDetails.Sports -> {
                    val game = details.game ?: continue
                    val caption = if (game.scored) context.getString(R.string.deck_tracker_game_score,
                        game.away, game.awayScore.toString(), game.home, game.homeScore.toString())
                    else context.getString(R.string.deck_tracker_game_matchup, game.away, game.home)
                    val date = game.kickoff?.atZone(paint.zone)?.format(
                        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(paint.locale),
                    ) ?: game.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(paint.locale))
                    caption to date
                }
            }
            val panel = panel(paint).apply {
                addView(text(entry.first, paint, true))
                addView(text(entry.second, paint))
                setOnClickListener { anchor -> onTracker(tile, anchor) }
            }
            val used = attachIfFits(trackersHost, panel, width, remaining) ?: continue
            remaining -= used
            if (remaining < dp(54)) break
        }
    }

    private fun Double.metric(label: Int, currency: String, locale: Locale): String? =
        takeIf { it.isFinite() && it > 0 }?.let { context.getString(label, formatStockPrice(it, locale), currency) }

    private fun HourlyWeather.display(locale: Locale, unit: String): String {
        val condition = context.getString(WeatherCode.getDescriptionRes(weatherCode))
        val value = String.format(locale, "%.0f%s", temperature, unit)
        return "$time $value $condition"
    }

    private fun panel(paint: Paint) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        minimumHeight = dp(48)
        isFocusable = true
        setPadding(dp(10), dp(6), dp(10), dp(6))
        background = GradientDrawable().apply {
            setColor(paint.palette.surfaceContainerHigh.toArgb())
            cornerRadius = dp(16).toFloat()
        }
    }

    private fun text(value: String, paint: Paint, title: Boolean = false) = TextView(context).apply {
        text = value
        textSize = if (title) 12f else 11f
        setTextColor((if (title) paint.palette.onSurface else paint.palette.onSurfaceVariant).toArgb())
        if (title) setTypeface(typeface, Typeface.BOLD)
    }

    private fun attachIfFits(host: LinearLayout, panel: View, width: Int, budget: Int): Int? {
        val contentWidth = width - dp(24)
        val verticalMargin = dp(6)
        if (contentWidth <= 0 || budget < dp(48) + verticalMargin) return null
        panel.measure(MeasureSpec.makeMeasureSpec(contentWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val used = panel.measuredHeight + verticalMargin
        if (used > budget) return null
        host.addView(panel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            marginStart = dp(12)
            marginEnd = dp(12)
            bottomMargin = verticalMargin
        })
        return used
    }
}
