package com.saulhdev.feeder.ui.weather

import com.saulhdev.feeder.ui.widgets.WidgetDensity

internal enum class WeatherDetail { NOW, METRICS, FORECAST }

internal data class WeatherCardLayout(
    val detail: WeatherDetail,
    val paddingDp: Int,
    val spacingDp: Int,
    val iconDp: Int,
    val fitInlineHours: Boolean = false,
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

/** A scrollable feed has no spare height by default. Both hosts measure this card
 * first and fit supplemental rows only into a separately measured gap. */
internal fun weatherBaseline(
    mode: String, width: Int, fontScale: Float,
    complexity: String = "auto", size: String = "auto", paired: Boolean = false,
): WeatherCardLayout {
    val density = when (mode) {
        "compact" -> WidgetDensity.COMPACT
        "balanced" -> WidgetDensity.BALANCED
        "rich" -> WidgetDensity.RICH
        else -> if (width < 270 * fontScale.coerceAtLeast(1f) || fontScale >= 1.3f)
            WidgetDensity.COMPACT else WidgetDensity.BALANCED
    }
    val base = weatherCardLayout(complexity, size, density)
    // Paired decks use the measured supplement instead, so periods never repeat.
    val inline = !paired && width in 1 until Int.MAX_VALUE && mode == "auto" && complexity == "auto" && size == "auto" &&
        base.detail == WeatherDetail.METRICS
    return base.copy(fitInlineHours = inline)
}
