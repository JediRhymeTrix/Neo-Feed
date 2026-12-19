package com.saulhdev.feeder.ui.widgets

internal data class WideDeckExpansion(
    val weatherExtraDp: Int = 0,
    val trackersExtraDp: Int = 0,
)

private const val MIN_USEFUL_SPACE_DP = 40
private const val MAX_EXPANSION_DP = 168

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
    if (!wide || weatherNaturalDp <= 0 || trackersNaturalDp <= 0) return WideDeckExpansion()
    val delta = trackersNaturalDp.toLong() - weatherNaturalDp.toLong()
    return when {
        delta >= MIN_USEFUL_SPACE_DP ->
            WideDeckExpansion(weatherExtraDp = delta.coerceAtMost(MAX_EXPANSION_DP.toLong()).toInt())
        delta <= -MIN_USEFUL_SPACE_DP ->
            WideDeckExpansion(trackersExtraDp = (-delta).coerceAtMost(MAX_EXPANSION_DP.toLong()).toInt())
        else -> WideDeckExpansion()
    }
}
