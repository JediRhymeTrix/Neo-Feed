package com.saulhdev.feeder.ui.weather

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
    widthDp: Int,
    heightDp: Int,
    fontScale: Float,
): WeatherCardLayout {
    val density = when (height) {
        "short" -> 0
        "standard" -> 1
        "roomy" -> 2
        else -> when {
            heightDp < 600 || widthDp < 340 || fontScale >= 1.3f -> 0
            heightDp >= 800 && widthDp >= 600 -> 2
            else -> 1
        }
    }
    val detail = when (complexity) {
        "now" -> WeatherDetail.NOW
        "metrics" -> WeatherDetail.METRICS
        "forecast" -> WeatherDetail.FORECAST
        else -> when {
            heightDp < 475 -> WeatherDetail.NOW
            heightDp < 590 || widthDp < 335 || fontScale >= 1.5f -> WeatherDetail.METRICS
            else -> WeatherDetail.FORECAST
        }
    }
    return when (density) {
        0 -> WeatherCardLayout(detail, 10, 5, 36)
        2 -> WeatherCardLayout(detail, 20, 12, 52)
        else -> WeatherCardLayout(detail, 16, 9, 46)
    }
}
