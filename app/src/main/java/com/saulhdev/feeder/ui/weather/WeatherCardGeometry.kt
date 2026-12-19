package com.saulhdev.feeder.ui.weather

import kotlin.math.roundToInt

internal const val WEATHER_HERO_FRACTION = .43f
internal const val WEATHER_INTERNAL_GAP_DP = 12

/** Only split a card whose content lane can hold both readable sections. */
internal fun useWideWeatherCard(contentWidthDp: Int, fontScale: Float, hasSupportingData: Boolean): Boolean {
    if (!hasSupportingData || fontScale >= 1.45f) return false
    return contentWidthDp >= (430 * fontScale.coerceIn(1f, 1.20f)).roundToInt()
}

internal fun weatherArtSize(widthDp: Int, iconDp: Int, fontScale: Float): Int {
    val target = if (fontScale >= 1.3f) iconDp + 8 else iconDp * 2
    return target.coerceAtMost((widthDp * .36f).roundToInt()).coerceAtLeast(1)
}
