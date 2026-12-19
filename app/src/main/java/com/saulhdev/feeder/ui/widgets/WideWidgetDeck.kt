package com.saulhdev.feeder.ui.widgets

import kotlin.math.roundToInt

internal const val WIDGET_WEATHER_FRACTION = .42f
internal const val WIDGET_DECK_GAP_DP = 10

/** A deck has to fit a weather card and two usable tracker columns in this surface's own lane. */
internal fun useWideWidgetDeck(widthDp: Int, fontScale: Float, weatherEnabled: Boolean, trackersEnabled: Boolean): Boolean {
    if (!weatherEnabled || !trackersEnabled || fontScale >= 1.45f) return false
    val minWidth = (600 * fontScale.coerceIn(1f, 1.20f)).roundToInt()
    return widthDp >= minWidth
}

internal fun widgetDeckPartWidth(widthDp: Int, weather: Boolean, wide: Boolean): Int {
    if (!wide) return widthDp.coerceAtLeast(0)
    val available = (widthDp - WIDGET_DECK_GAP_DP).coerceAtLeast(0)
    val weatherDp = (available * WIDGET_WEATHER_FRACTION).roundToInt()
    return if (weather) weatherDp else available - weatherDp
}
