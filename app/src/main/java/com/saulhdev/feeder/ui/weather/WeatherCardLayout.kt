package com.saulhdev.feeder.ui.weather

import com.saulhdev.feeder.ui.widgets.WidgetDensity
import com.saulhdev.feeder.ui.widgets.resolveWidgetDensity

internal enum class WeatherDetail { NOW, METRICS, FORECAST }

internal data class WeatherCardLayout(
    val detail: WeatherDetail,
    val paddingDp: Int,
    val spacingDp: Int,
    val iconDp: Int,
)

internal fun weatherCardLayout(
    complexity: String,
    height: String,
    density: WidgetDensity,
): WeatherCardLayout {
    val size = when (height) {
        "short" -> WidgetDensity.COMPACT
        "standard" -> WidgetDensity.BALANCED
        "roomy" -> WidgetDensity.RICH
        else -> density
    }
    val detail = when (complexity) {
        "now" -> WeatherDetail.NOW
        "metrics" -> WeatherDetail.METRICS
        "forecast" -> WeatherDetail.FORECAST
        else -> when (density) {
            WidgetDensity.COMPACT -> WeatherDetail.NOW
            WidgetDensity.BALANCED -> WeatherDetail.METRICS
            WidgetDensity.RICH -> WeatherDetail.FORECAST
        }
    }
    return when (size) {
        WidgetDensity.COMPACT -> WeatherCardLayout(detail, 10, 5, 36)
        WidgetDensity.BALANCED -> WeatherCardLayout(detail, 16, 9, 46)
        WidgetDensity.RICH -> WeatherCardLayout(detail, 20, 12, 52)
    }
}

/** Keep the natural deck baseline independent of its neighbor. Standalone cards
 * can use the viewport when there is no second column to measure against. */
internal fun weatherBaseline(
    mode: String, width: Int, height: Int, fontScale: Float, paired: Boolean,
    complexity: String = "auto", size: String = "auto",
): WeatherCardLayout {
    val tier = resolveWidgetDensity(mode, width, height, fontScale)
    val base = weatherCardLayout(complexity, size, tier)
    if (paired || mode != "auto" || complexity != "auto" || size != "auto" ||
        height <= 500 || fontScale >= 1.3f) return base
    val usable = width / fontScale.coerceAtLeast(1f)
    return when {
        usable >= 336 && height >= 670 -> base.copy(detail = WeatherDetail.FORECAST)
        usable >= 270 -> base.copy(detail = WeatherDetail.METRICS)
        else -> base
    }
}
