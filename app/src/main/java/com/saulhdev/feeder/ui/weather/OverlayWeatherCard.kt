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
import kotlin.math.roundToInt

/** Shared card renderer for the app and launcher windows without a Compose owner. */
internal class OverlayWeatherCard(
    private val card: FrameLayout,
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
        val show: Boolean, val widthDp: Int, val fontScale: Float, val locale: java.util.Locale, val dpi: Int,
    )

    fun bind(
        enabled: Boolean, permissionDismissed: Boolean, state: WeatherState,
        palette: ColorScheme, layout: WeatherCardLayout, cardWidthDp: Int, fontScale: Float,
    ) {
        val show = enabled && state != WeatherState.Idle &&
            !(state == WeatherState.LocationPermissionRequired && permissionDismissed)
        val config = context.resources.configuration
        val next = Render(state, palette, layout, show, cardWidthDp, fontScale, config.locales[0], config.densityDpi)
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

        if (card is MaterialCardView) {
            card.setCardBackgroundColor(palette.surfaceContainerHigh.toArgb())
            card.strokeColor = palette.outlineVariant.toArgb()
        } else {
            card.background = rounded(palette.surfaceContainerHigh.toArgb(), 28)
            card.clipToOutline = true
            card.foreground = android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(palette.onSurface.copy(alpha = .10f).toArgb()), null, null,
            )
        }
        val content = vertical().apply {
            setPadding(dp(layout.paddingDp), dp(layout.paddingDp), dp(layout.paddingDp), dp(layout.paddingDp))
        }
        card.addView(content, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val primary = palette.onSurface.toArgb()
        val secondary = palette.onSurfaceVariant.toArgb()

        when (state) {
            is WeatherState.Success -> {
                val weather = state.weather
                val tint = when {
                    !weather.isDay -> palette.tertiaryContainer
                    weather.weatherCode >= 45 -> palette.secondaryContainer
                    else -> palette.primaryContainer
                }
                content.background = GradientDrawable(
                    if (card.layoutDirection == View.LAYOUT_DIRECTION_RTL)
                        GradientDrawable.Orientation.TR_BL else GradientDrawable.Orientation.TL_BR,
                    intArrayOf(tint.copy(alpha = .38f).toArgb(), palette.surfaceContainerHigh.toArgb()),
                ).apply { cornerRadius = dp(28).toFloat() }
                packedWeather(content, weather, layout, palette, cardWidthDp, fontScale)
                if (weather.failure != null) {
                    content.addView(label("Cached · " + weather.failure, 12f, palette.error.toArgb()))
                }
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
            val split = horizontal()
            val partsWidth = (contentWidth - WEATHER_INTERNAL_GAP_DP).coerceAtLeast(1)
            val heroWidth = (partsWidth * WEATHER_HERO_FRACTION).roundToInt()
            split.addView(current(weather, layout, palette, heroWidth, fontScale),
                LinearLayout.LayoutParams(0, WRAP_CONTENT, WEATHER_HERO_FRACTION))
            val supportWidth = partsWidth - heroWidth
            val support = supportingWeather(weather, layout, palette, metrics, hours, supportWidth)
            split.addView(support,
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f - WEATHER_HERO_FRACTION).apply {
                    marginStart = dp(WEATHER_INTERNAL_GAP_DP)
                })
            if (layout.fitInlineHours && weather.hourly.size >= 2) {
                // Measure the natural split first. Only use the space already occupied by
                // the hero, and reject the whole strip if it wraps or would require scrolling.
                val exact = MeasureSpec.makeMeasureSpec(dp(contentWidth), MeasureSpec.EXACTLY)
                val natural = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                split.measure(exact, natural)
                val baseline = split.measuredHeight
                val lane = support.measuredWidth
                val count = (lane / (dp(58) * fontScale.coerceAtLeast(1f))).toInt().coerceAtMost(6)
                val periods = weather.hourly.filter { it.time.isNotBlank() && it.temperature.isFinite() }.take(count)
                if (periods.size >= 2 && baseline > support.measuredHeight) {
                    val strip = hourly(periods, weather.unit, lane, layout, palette)
                    if (strip is HorizontalScrollView) {
                        forecastRail = null
                    } else {
                        support.addSpaced(strip, 6)
                        split.measure(exact, natural)
                        if (split.measuredHeight > baseline) support.removeView(strip)
                    }
                }
            }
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
        val compact = layout.detail == WeatherDetail.NOW
        val temp = label(degrees(weather.temperature, weather.unit),
            if (compact || fontScale >= 1.3f) 30f else 40f, primary, true)
        val artDp = weatherArtSize(availableWidthDp, layout.iconDp, fontScale)
        val art = icon(weather.weatherCode, weather.isDay)
        val artParams = LinearLayout.LayoutParams(dp(artDp), dp(artDp))
        // Measure the localized temperature, including negative values and the unit.
        val inline = naturalWidth(temp) + dp(artDp + 10) <= dp(availableWidthDp)
        val readings = vertical().apply {
            addView(temp)
            addSpaced(label(context.getString(WeatherCode.getDescriptionRes(weather.weatherCode)),
                14f, primary), 1)
            if (!compact && weather.rangeAvailable && weather.maxTemp.isFinite() && weather.minTemp.isFinite()) {
                addSpaced(label(context.getString(R.string.weather_max_min,
                    degrees(weather.maxTemp, weather.unit), degrees(weather.minTemp, weather.unit)),
                    13f, secondary), 4)
            }
        }
        return vertical().apply {
            if (weather.cityName.isNotBlank()) {
                addView(label(weather.cityName, 15f, primary, true).apply {
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                })
            }
            if (inline) {
                val hero = horizontal().apply {
                    addView(readings, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                    addView(art, artParams.apply { marginStart = dp(10) })
                }
                addSpaced(hero, 4)
            } else {
                addView(art, artParams)
                addSpaced(readings, 2)
            }
        }
    }

    private fun currentMetrics(weather: WeatherData, detail: WeatherDetail): List<String> = buildList {
        if (weather.apparentAvailable && weather.apparentTemperature.isFinite()) {
            add(context.getString(R.string.weather_feels_like, weather.apparentLabel()))
        }
        if (weather.windSpeed.isFinite() && weather.windSpeed >= 0) add(context.getString(R.string.weather_outlook_wind, weather.windLabel()))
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
                val pad = dp(if (layout.fitInlineHours || layout.iconDp <= 36) 4 else 6)
                setPadding(pad, pad, pad, pad)
                background = rounded(palette.surfaceContainer.toArgb(), 13)
                val temp = degrees(point.temperature, "°")
                contentDescription = context.getString(
                    R.string.overlay_weather_hour_accessibility, point.time,
                    context.getString(WeatherCode.getDescriptionRes(point.weatherCode)), degrees(point.temperature, unit),
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                addView(label(point.time, 12f, palette.onSurfaceVariant.toArgb()).hideFromAccessibility())
                val art = icon(point.weatherCode, point.isDay)
                val reading = label(temp, 12f, palette.onSurface.toArgb(), true).hideFromAccessibility()
                if (layout.fitInlineHours) {
                    addView(horizontal().apply {
                        addView(art, LinearLayout.LayoutParams(dp(18), dp(18)))
                        addView(reading, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                            marginStart = dp(3)
                        })
                    })
                } else {
                    addView(art, LinearLayout.LayoutParams(dp(24), dp(24)).apply { topMargin = dp(2) })
                    addView(reading)
                }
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
        imageTintList = null
        setImageResource(WeatherCode.getIconRes(code, isDay))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private fun LinearLayout.addSpaced(view: View, gap: Int) = addView(
        view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(gap) }
    )
    private fun dp(value: Int) = (context.resources.displayMetrics.density * value).roundToInt()
}
