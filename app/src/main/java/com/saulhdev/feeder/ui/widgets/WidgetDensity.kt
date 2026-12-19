package com.saulhdev.feeder.ui.widgets

internal enum class WidgetDensity { COMPACT, BALANCED, RICH }

/** Explicit choices control content; Auto reads usable space and system text size. */
internal fun resolveWidgetDensity(mode: String, widthDp: Int, heightDp: Int, fontScale: Float): WidgetDensity =
    when (mode) {
        "compact" -> WidgetDensity.COMPACT
        "balanced" -> WidgetDensity.BALANCED
        "rich" -> WidgetDensity.RICH
        else -> when {
            widthDp in 1..399 || heightDp in 1..500 || fontScale >= 1.30f -> WidgetDensity.COMPACT
            widthDp >= 620 && heightDp >= 630 && fontScale <= 1.15f -> WidgetDensity.RICH
            else -> WidgetDensity.BALANCED
        }
    }

internal fun artworkHeightDp(density: WidgetDensity) = when (density) {
    WidgetDensity.COMPACT -> 48
    WidgetDensity.BALANCED -> 66
    WidgetDensity.RICH -> 104
}

internal fun artworkBackgroundDetails(density: WidgetDensity) = when (density) {
    WidgetDensity.COMPACT -> 5
    WidgetDensity.BALANCED -> 14
    WidgetDensity.RICH -> 24
}
