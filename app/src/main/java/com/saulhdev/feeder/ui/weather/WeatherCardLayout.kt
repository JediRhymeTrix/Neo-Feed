package com.saulhdev.feeder.ui.weather

import com.saulhdev.feeder.ui.widgets.WidgetDensity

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
