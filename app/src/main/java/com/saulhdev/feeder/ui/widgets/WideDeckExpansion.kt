package com.saulhdev.feeder.ui.widgets

import kotlin.math.roundToInt

internal data class WideDeckExpansion(
    val weatherExtraDp: Int = 0,
    val trackersExtraDp: Int = 0,
)

private const val MIN_USEFUL_SPACE_DP = 40
private const val MAX_TRACKER_DP = 168
private const val MAX_WEATHER_DP = 420

/**
 * Only the shorter, naturally measured wide-deck column can expand. Because this
 * compares *base* measurements rather than enriched content, the other column
 * cannot start a new round of mutual growth. Callers choose content that fits.
 */
internal fun decideWideDeckExpansion(
    wide: Boolean,
    weatherNaturalDp: Int,
    trackersNaturalDp: Int,
): WideDeckExpansion {
    if (!wide || weatherNaturalDp !in 1 until Int.MAX_VALUE || trackersNaturalDp !in 1 until Int.MAX_VALUE)
        return WideDeckExpansion()
    val delta = trackersNaturalDp.toLong() - weatherNaturalDp.toLong()
    return when {
        delta >= MIN_USEFUL_SPACE_DP ->
            WideDeckExpansion(weatherExtraDp = delta.coerceAtMost(MAX_WEATHER_DP.toLong()).toInt())
        delta <= -MIN_USEFUL_SPACE_DP ->
            WideDeckExpansion(trackersExtraDp = (-delta).coerceAtMost(MAX_TRACKER_DP.toLong()).toInt())
        else -> WideDeckExpansion()
    }
}

/** Inputs are the natural heights of the two visible siblings, never parent
 * constraints or viewport bounds. Reserve the same gap in both hosts. */
internal fun weatherBudgetPx(
    paired: Boolean, weatherPx: Int, neighborPx: Int, density: Float,
): Int {
    if (!paired || weatherPx <= 0 || neighborPx <= weatherPx || neighborPx == Int.MAX_VALUE ||
        !density.isFinite() || density <= 0f) return 0
    val remaining = minOf(neighborPx - weatherPx, (MAX_WEATHER_DP * density).roundToInt()) -
        (WIDGET_DECK_GAP_DP * density).roundToInt()
    return if (remaining >= (48 * density).roundToInt()) remaining else 0
}
