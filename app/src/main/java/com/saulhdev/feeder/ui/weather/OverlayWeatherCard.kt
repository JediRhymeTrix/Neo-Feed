package com.saulhdev.feeder.ui.weather

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.card.MaterialCardView
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.weather.WeatherCode
import com.saulhdev.feeder.data.weather.WeatherData
import com.saulhdev.feeder.data.weather.HourlyWeather
import com.saulhdev.feeder.data.weather.WeatherState
import com.saulhdev.feeder.data.weather.apparentLabel
import com.saulhdev.feeder.data.weather.humidityLabel
import com.saulhdev.feeder.data.weather.windLabel
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Native twin of WeatherSuccessCard for launcher-hosted windows, which have no Compose owner. */
internal class OverlayWeatherCard(
    private val card: MaterialCardView,
    private val details: (WeatherData) -> Unit,
    private val retry: () -> Unit,
    private val enableLocation: () -> Unit,
) {
    private val context get() = card.context
    private var lastRender: Render? = null
    private var forecastRail: HorizontalScrollView? = null
    private var forecastScroll = 0

    private data class Render(
        val state: WeatherState, val palette: ColorScheme, val layout: WeatherCardLayout,
        val show: Boolean, val widthDp: Int, val fontScale: Float,
    )

    fun bind(
        enabled: Boolean, permissionDismissed: Boolean, state: WeatherState,
        palette: ColorScheme, layout: WeatherCardLayout, cardWidthDp: Int, fontScale: Float,
    ) {
        val show = enabled && state != WeatherState.Idle &&
            !(state == WeatherState.LocationPermissionRequired && permissionDismissed)
        val next = Render(state, palette, layout, show, cardWidthDp, fontScale)
        if (lastRender == next) return
        lastRender = next

        card.visibility = if (show) View.VISIBLE else View.GONE
        forecastRail?.takeIf { it.isLaidOut }?.let { forecastScroll = it.scrollX }
        forecastRail = null
        card.removeAllViews()
        card.setOnClickListener(null)
        card.isClickable = false
        card.isFocusable = false
        if (!show) return

        card.setCardBackgroundColor(palette.surfaceContainerHigh.toArgb())
        card.strokeColor = palette.outlineVariant.toArgb()
        val content = vertical().apply {
            setPadding(dp(layout.paddingDp), dp(layout.paddingDp), dp(layout.paddingDp), dp(layout.paddingDp))
        }
        card.addView(content, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val primary = palette.onSurface.toArgb()
        val secondary = palette.onSurfaceVariant.toArgb()

        when (state) {
            is WeatherState.Success -> {
                val weather = state.weather
                val tint = if (weather.isDay) palette.primaryContainer else palette.tertiaryContainer
                content.background = GradientDrawable(
                    if (card.layoutDirection == View.LAYOUT_DIRECTION_RTL)
                        GradientDrawable.Orientation.TR_BL else GradientDrawable.Orientation.TL_BR,
                    intArrayOf(tint.copy(alpha = .38f).toArgb(), palette.surfaceContainerHigh.toArgb()),
                ).apply { cornerRadius = dp(28).toFloat() }
                packedWeather(content, weather, layout, palette, cardWidthDp, fontScale)
                action { details(weather) }
            }
            WeatherState.Loading -> {
                val row = horizontal()
                row.addView(ProgressBar(context).apply {
                    indeterminateTintList = ColorStateList.valueOf(palette.primary.toArgb())
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(dp(20), dp(20)))
                row.addView(label(context.getString(R.string.weather_loading), 14f, secondary),
                    LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(10) })
                content.addView(row)
            }
            is WeatherState.Error -> {
                content.addView(label(state.message, 14f, palette.error.toArgb()))
                content.addSpaced(label(context.getString(R.string.weather_tap_to_retry), 13f,
                    palette.primary.toArgb()), layout.spacingDp)
                action(retry)
            }
            WeatherState.LocationPermissionRequired -> {
                content.addView(label(context.getString(R.string.weather_location_permission_required), 14f, primary))
                content.addSpaced(label(context.getString(R.string.weather_enable_location), 13f,
                    palette.primary.toArgb()), layout.spacingDp)
                action(enableLocation)
            }
            WeatherState.Idle -> Unit
        }
    }

    private fun action(onClick: () -> Unit) {
        card.isFocusable = true
        card.setOnClickListener { onClick() }
    }

    private fun packedWeather(
        host: LinearLayout, weather: WeatherData, layout: WeatherCardLayout, palette: ColorScheme,
        cardWidthDp: Int, fontScale: Float,
    ) {
        val contentWidth = (cardWidthDp - layout.paddingDp * 2).coerceAtLeast(1)
        val metrics = if (layout.detail == WeatherDetail.NOW) emptyList() else currentMetrics(weather, layout.detail)
        val hours = if (layout.detail == WeatherDetail.FORECAST) weather.hourly.take(6)
            .filter { it.time.isNotBlank() && it.temperature.isFinite() } else emptyList()
        val wide = useWideWeatherCard(contentWidth, fontScale, metrics.isNotEmpty() || hours.isNotEmpty())
        if (wide) {
            val split = horizontal().apply { gravity = Gravity.TOP }
            val partsWidth = (contentWidth - WEATHER_INTERNAL_GAP_DP).coerceAtLeast(1)
            val heroWidth = (partsWidth * WEATHER_HERO_FRACTION).roundToInt()
            split.addView(current(weather, layout, palette, heroWidth, fontScale),
                LinearLayout.LayoutParams(0, WRAP_CONTENT, WEATHER_HERO_FRACTION))
            split.addView(supportingWeather(weather, layout, palette, metrics, hours, partsWidth - heroWidth),
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f - WEATHER_HERO_FRACTION).apply {
                    marginStart = dp(WEATHER_INTERNAL_GAP_DP)
                })
            host.addView(split, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        } else {
            host.addView(current(weather, layout, palette, contentWidth, fontScale),
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            if (metrics.isNotEmpty() || hours.isNotEmpty() ||
                (layout.detail == WeatherDetail.FORECAST && weather.source.isNotBlank())) {
                host.addSpaced(supportingWeather(weather, layout, palette, metrics, hours, contentWidth),
                    layout.spacingDp.coerceAtMost(8))
            }
        }
    }

    private fun current(
        weather: WeatherData, layout: WeatherCardLayout, palette: ColorScheme, availableWidthDp: Int, fontScale: Float,
    ): View {
        val primary = palette.onSurface.toArgb()
        val secondary = palette.onSurfaceVariant.toArgb()
        val title = label(weather.cityName, 16f, primary, true).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        val range = if (layout.detail != WeatherDetail.NOW && weather.maxTemp.isFinite() && weather.minTemp.isFinite()) {
            label(context.getString(R.string.weather_max_min,
                degrees(weather.maxTemp, weather.unit), degrees(weather.minTemp, weather.unit)), 12f, secondary)
        } else null
        val now = horizontal().apply {
            addView(icon(weather.weatherCode, weather.isDay).apply {
                background = rounded(if (weather.isDay) palette.primaryContainer.toArgb()
                    else palette.tertiaryContainer.toArgb(), 15)
                val inset = dp(if (layout.iconDp <= 36) 4 else 6)
                setPadding(inset, inset, inset, inset)
            }, LinearLayout.LayoutParams(dp(layout.iconDp), dp(layout.iconDp)))
            val temperature = vertical().apply {
                addView(label(degrees(weather.temperature, weather.unit),
                    if (layout.iconDp <= 36) 26f else 34f, primary, true))
                addView(label(context.getString(WeatherCode.getDescriptionRes(weather.weatherCode)), 13f, secondary))
            }
            addView(temperature, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(8) })
        }
        val splitHero = fontScale < 1.45f &&
            availableWidthDp >= ceil(254 * fontScale.coerceIn(1f, 1.2f)).toInt()
        return if (splitHero) horizontal().apply {
            val location = vertical().apply {
                addView(title)
                range?.let { addSpaced(it, 3) }
            }
            addView(now, LinearLayout.LayoutParams(0, WRAP_CONTENT, .54f))
            addView(location, LinearLayout.LayoutParams(0, WRAP_CONTENT, .46f).apply { marginStart = dp(12) })
        } else vertical().apply {
            if (range != null && fontScale < 1.45f &&
                availableWidthDp >= ceil(198 * fontScale.coerceIn(1f, 1.2f)).toInt()) {
                val heading = horizontal().apply {
                    gravity = Gravity.TOP
                    addView(title, LinearLayout.LayoutParams(0, WRAP_CONTENT, .54f))
                    addView(range, LinearLayout.LayoutParams(0, WRAP_CONTENT, .46f).apply { marginStart = dp(8) })
                }
                addView(heading, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            } else {
                addView(title, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                range?.let { addSpaced(it, 3) }
            }
            addSpaced(now, layout.spacingDp.coerceIn(4, 8))
        }
    }

    private fun currentMetrics(weather: WeatherData, detail: WeatherDetail): List<String> = buildList {
        if (weather.apparentAvailable && weather.apparentTemperature.isFinite()) {
            add(context.getString(R.string.weather_feels_like, weather.apparentLabel()))
        }
        if (weather.windSpeed.isFinite() && weather.windSpeed >= 0) add(weather.windLabel())
        if (weather.humidity in 0..100) add(context.getString(R.string.weather_humidity_pill, weather.humidityLabel()))
        if (detail == WeatherDetail.FORECAST) weather.rainChance?.takeIf { it in 0..100 }?.let {
            add(context.getString(R.string.weather_chance_pill, it))
        }
    }

    private fun supportingWeather(
        weather: WeatherData, layout: WeatherCardLayout, palette: ColorScheme, metrics: List<String>,
        hours: List<HourlyWeather>, availableWidthDp: Int,
    ): LinearLayout = vertical().apply {
        val width = dp(availableWidthDp.coerceAtLeast(1))
        val secondary = palette.onSurfaceVariant.toArgb()
        if (metrics.isNotEmpty()) {
            val chips = metrics.map { metric ->
                label(metric, 12f, secondary).apply {
                    gravity = Gravity.CENTER
                    background = rounded(palette.surfaceContainerHighest.toArgb(), 16)
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                }
            }
            addView(flowMetrics(chips, width), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        if (hours.isNotEmpty()) {
            val heading = label(context.getString(R.string.weather_forecast_hourly), 12f, secondary, true)
            addSpaced(heading, if (metrics.isNotEmpty()) 7 else 0)
            addSpaced(hourly(hours, weather.unit, width, layout, palette), 4)
        }
        if (layout.detail == WeatherDetail.FORECAST && weather.source.isNotBlank()) {
            addSpaced(label(weather.source, 11f, secondary), 4)
        }
    }

    /** Pack each real metric once, expand the used row rather than leaving blank cells. */
    private fun flowMetrics(chips: List<TextView>, width: Int): LinearLayout = vertical().apply {
        val gap = dp(5)
        val lines = mutableListOf<MutableList<Pair<TextView, Int>>>()
        var used = 0
        for (chip in chips) {
            val natural = naturalWidth(chip).coerceAtMost(width)
            if (lines.isEmpty() || used + gap + natural > width) {
                lines.add(mutableListOf())
                used = 0
            }
            if (used > 0) used += gap
            lines.last().add(chip to natural)
            used += natural
        }
        lines.forEachIndexed { index, line ->
            val row = horizontal().apply { gravity = Gravity.TOP }
            line.forEachIndexed { i, (chip, natural) ->
                row.addView(chip, LinearLayout.LayoutParams(natural, WRAP_CONTENT, 1f).apply {
                    if (i != 0) marginStart = gap
                })
            }
            addSpaced(row, if (index == 0) 0 else 4)
        }
    }

    private fun hourly(
        forecast: List<HourlyWeather>, unit: String, width: Int, layout: WeatherCardLayout, palette: ColorScheme,
    ): View {
        val row = horizontal().apply { gravity = Gravity.TOP }
        val gap = dp(5)
        val tiles = forecast.map { point ->
            vertical().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                val pad = dp(if (layout.iconDp <= 36) 4 else 6)
                setPadding(pad, pad, pad, pad)
                background = rounded(palette.surfaceContainer.toArgb(), 13)
                val temp = degrees(point.temperature, "°")
                contentDescription = context.getString(
                    R.string.overlay_weather_hour_accessibility, point.time,
                    context.getString(WeatherCode.getDescriptionRes(point.weatherCode)), degrees(point.temperature, unit),
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                addView(label(point.time, 11f, palette.onSurfaceVariant.toArgb()).hideFromAccessibility())
                addView(icon(point.weatherCode, point.isDay), LinearLayout.LayoutParams(dp(18), dp(18)).apply { topMargin = dp(2) })
                addView(label(temp, 12f, palette.onSurface.toArgb(), true).hideFromAccessibility())
            }
        }
        val sizes = tiles.map(::naturalWidth)
        val fits = sizes.sum() + (sizes.size - 1) * gap <= width
        tiles.forEachIndexed { i, tile ->
            row.addView(tile, LinearLayout.LayoutParams(sizes[i], WRAP_CONTENT,
                if (fits && sizes.size > 1) 1f else 0f).apply { if (i != 0) marginStart = gap })
        }
        if (fits) return row
        return HorizontalScrollView(context).apply {
            forecastRail = this
            isHorizontalScrollBarEnabled = false
            addView(row)
            post { if (forecastRail === this) scrollTo(forecastScroll, 0) }
        }
    }

    private fun naturalWidth(view: View): Int {
        val unconstrained = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        view.measure(unconstrained, unconstrained)
        return view.measuredWidth.coerceAtLeast(1)
    }

    private fun TextView.hideFromAccessibility(): TextView = apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun degrees(value: Double, unit: String) = if (value.isFinite()) "${value.roundToInt()}$unit" else "—"
    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }
    private fun vertical() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun horizontal() = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun label(value: String, sp: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = sp
        includeFontPadding = false
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }
    private fun icon(code: Int, isDay: Boolean) = ImageView(context).apply {
        setImageResource(WeatherCode.getIconRes(code, isDay))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private fun LinearLayout.addSpaced(view: View, gap: Int) = addView(
        view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(gap) }
    )
    private fun dp(value: Int) = (context.resources.displayMetrics.density * value).roundToInt()
}
