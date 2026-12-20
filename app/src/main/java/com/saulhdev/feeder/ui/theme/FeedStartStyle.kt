package com.saulhdev.feeder.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils

internal data class FeedStartStyle(val fill: Color, val icon: Color, val outline: Color?)

internal fun feedStartStyle(palette: ColorScheme, frosted: Boolean): FeedStartStyle {
    val base = palette.surfaceContainerHigh
    // Match the card wash, but keep a solid backing over scrolling photos and launcher wallpaper.
    val fill = if (frosted) lerp(base, palette.primaryContainer, .18f) else base
    fun contrast(color: Color) = ColorUtils.calculateContrast(color.toArgb(), fill.toArgb())
    val icon = when {
        contrast(palette.primary) >= 4.5 -> palette.primary
        contrast(palette.onSurface) >= 4.5 -> palette.onSurface
        contrast(Color.Black) >= 4.5 -> Color.Black
        else -> Color.White
    }
    return FeedStartStyle(fill, icon, if (frosted) palette.outlineVariant else null)
}
