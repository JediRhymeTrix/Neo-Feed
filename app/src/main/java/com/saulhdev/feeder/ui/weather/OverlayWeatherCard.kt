package com.saulhdev.feeder.ui.weather

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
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
import com.google.android.material.chip.ChipGroup
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.weather.WeatherCode
import com.saulhdev.feeder.data.weather.WeatherData
import com.saulhdev.feeder.data.weather.WeatherState
import com.saulhdev.feeder.data.weather.apparentLabel
import com.saulhdev.feeder.data.weather.humidityLabel
import com.saulhdev.feeder.data.weather.windLabel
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

    private data class Render(
        val state: WeatherState, val palette: ColorScheme, val layout: WeatherCardLayout,
        val show: Boolean, val fontScale: Float,
    )

    fun bind(
        enabled: Boolean, permissionDismissed: Boolean, state: WeatherState,
        palette: ColorScheme, layout: WeatherCardLayout,
    ) {
        val show = enabled && state != WeatherState.Idle &&
            !(state == WeatherState.LocationPermissionRequired && permissionDismissed)
        val next = Render(state, palette, layout, show, context.resources.configuration.fontScale)
        if (lastRender == next) return
        lastRender = next

        card.visibility = if (show) View.VISIBLE else View.GONE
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
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(tint.copy(alpha = .38f).toArgb(), palette.surfaceContainerHigh.toArgb()),
                ).apply { cornerRadius = dp(28).toFloat() }
                current(content, weather, layout, primary, secondary)
                if (layout.detail != WeatherDetail.NOW) {
                    metrics(content, weather, layout, palette)
                }
                if (layout.detail == WeatherDetail.FORECAST) {
                    hourly(content, weather, layout, palette)
                    if (weather.source.isNotBlank()) {
                        content.addSpaced(label(weather.source, 11f, secondary), layout.spacingDp)
                    }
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

    private fun current(
        host: LinearLayout, weather: WeatherData, layout: WeatherCardLayout, primary: Int, secondary: Int,
    ) {
        val line = horizontal()
        line.addView(label(weather.cityName, 16f, primary, true).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val range = context.getString(R.string.weather_max_min,
            degrees(weather.maxTemp, weather.unit), degrees(weather.minTemp, weather.unit))
        val configuration = context.resources.configuration
        if (layout.detail == WeatherDetail.NOW) {
            host.addView(line, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        } else if (configuration.fontScale >= 1.5f || configuration.screenWidthDp in 1..320) {
            host.addView(line, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            host.addSpaced(label(range, 13f, secondary), 3)
        } else {
            line.addView(label(range, 13f, secondary), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                marginStart = dp(7)
            })
            host.addView(line, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        val current = horizontal()
        current.addView(icon(weather.weatherCode, weather.isDay), LinearLayout.LayoutParams(dp(layout.iconDp), dp(layout.iconDp)))
        current.addView(vertical().apply {
            addView(label(degrees(weather.temperature, weather.unit),
                if (layout.iconDp <= 36) 26f else 34f, primary))
            addView(label(context.getString(WeatherCode.getDescriptionRes(weather.weatherCode)), 14f, secondary))
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(12) })
        host.addSpaced(current, layout.spacingDp)
    }

    private fun metrics(host: LinearLayout, weather: WeatherData, layout: WeatherCardLayout, palette: ColorScheme) {
        val chips = ChipGroup(context).apply { setChipSpacing(dp(6)) }
        val metrics = listOfNotNull(
            weather.apparentLabel().takeIf { weather.apparentAvailable }?.let {
                context.getString(R.string.weather_feels_like, it)
            },
            weather.windLabel(),
            context.getString(R.string.weather_humidity_pill, weather.humidityLabel()),
            weather.rainChance?.takeIf { layout.detail == WeatherDetail.FORECAST }?.let {
                context.getString(R.string.weather_chance_pill, it)
            },
        )
        metrics.forEach { metric ->
            chips.addView(label(metric, 12f, palette.onSurfaceVariant.toArgb()).apply {
                background = rounded(palette.surfaceContainerHighest.toArgb(), 22)
                setPadding(dp(10), dp(5), dp(10), dp(5))
            })
        }
        host.addSpaced(chips, layout.spacingDp)
    }

    private fun hourly(host: LinearLayout, weather: WeatherData, layout: WeatherCardLayout, palette: ColorScheme) {
        if (weather.hourly.isEmpty()) return
        val hours = horizontal()
        weather.hourly.take(6).forEachIndexed { index, point ->
            val tile = vertical().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                val size = if (layout.iconDp <= 36) 5 else 8
                setPadding(dp(size), dp(size), dp(size), dp(size))
                background = rounded(palette.surfaceContainer.toArgb(), 16)
                val temp = degrees(point.temperature, "°")
                contentDescription = context.getString(
                    R.string.overlay_weather_hour_accessibility, point.time,
                    context.getString(WeatherCode.getDescriptionRes(point.weatherCode)), temp,
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                addView(label(point.time, 11f, palette.onSurfaceVariant.toArgb()).hideFromAccessibility())
                addView(icon(point.weatherCode, point.isDay), LinearLayout.LayoutParams(dp(19), dp(19)).apply {
                    topMargin = dp(3)
                })
                addView(label(temp, 12f, palette.onSurface.toArgb()).hideFromAccessibility())
            }
            hours.addView(tile, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                if (index != 0) marginStart = dp(8)
            })
        }
        host.addSpaced(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(hours)
        }, layout.spacingDp)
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
