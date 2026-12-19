package com.saulhdev.feeder.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamicColorScheme
import com.saulhdev.feeder.data.entity.NeoTheme

@RequiresApi(Build.VERSION_CODES.S)
fun dynamicBlackColorScheme(context: Context) =
    dynamicDarkColorScheme(context)
        .copy(
            background = Color.Black,
            surfaceContainerLowest = Color.Black,
        )

internal fun feedCardSurface(palette: ColorScheme, isRead: Boolean): Color =
    if (isRead) palette.surfaceContainer else palette.surfaceContainerHighest

internal fun resolveFeedDarkMode(theme: NeoTheme, systemDark: Boolean): Boolean =
    when (theme.nightMode) {
        AppCompatDelegate.MODE_NIGHT_NO -> false
        AppCompatDelegate.MODE_NIGHT_YES -> true
        else -> systemDark
    }

internal fun resolveOverlayDarkMode(
    theme: NeoTheme,
    systemDark: Boolean,
    followLauncher: Boolean,
    launcherUiMode: Int,
): Boolean {
    if (!followLauncher) return resolveFeedDarkMode(theme, systemDark)
    return when (launcherUiMode and Configuration.UI_MODE_NIGHT_MASK) {
        Configuration.UI_MODE_NIGHT_YES -> true
        Configuration.UI_MODE_NIGHT_NO -> false
        else -> systemDark
    }
}

internal fun resolveFeedColorScheme(
    context: Context,
    theme: NeoTheme,
    dark: Boolean,
): ColorScheme =
    if (theme.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark && theme.blackOnDark) dynamicBlackColorScheme(context)
        else if (dark) dynamicDarkColorScheme(context)
        else dynamicLightColorScheme(context)
    } else {
        resolveSeedColorScheme(theme, dark)
    }

internal fun resolveSeedColorScheme(theme: NeoTheme, dark: Boolean): ColorScheme =
    dynamicColorScheme(
        seedColor = Color(theme.seedColor),
        isDark = dark,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        contrastLevel = theme.contrast,
        isAmoled = theme.blackOnDark,
        style = PaletteStyle.entries[theme.paletteStyle],
    )

val LocalFrostedFeed = staticCompositionLocalOf { false }

internal fun displayFeedTitle(value: String, fallback: String): String =
    value.trim().replace(Regex("[\\r\\n]+"), " ").let {
        if (it.isBlank()) fallback
        else it.substring(0, it.offsetByCodePoints(0, minOf(40, it.codePointCount(0, it.length))))
    }

@Composable
fun AppTheme(
    themePref: NeoTheme,
    frosted: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dark = resolveFeedDarkMode(themePref, isSystemInDarkTheme())
    // Read system colors on recomposition, as before; remember computed custom palettes.
    val colorScheme =
        if (themePref.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            resolveFeedColorScheme(context, themePref, dark)
        } else {
            remember(context, themePref, dark) { resolveFeedColorScheme(context, themePref, dark) }
        }

    ResolvedFeedTheme(colorScheme, frosted, content)
}

@Composable
internal fun ResolvedFeedTheme(
    colorScheme: ColorScheme,
    frosted: Boolean = false,
    content: @Composable () -> Unit,
) {
    val shapes = remember {
        Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(25.dp), extraLarge = RoundedCornerShape(30.dp))
    }
    CompositionLocalProvider(LocalFrostedFeed provides frosted) {
        MaterialTheme(colorScheme = colorScheme, typography = Typography, shapes = shapes, content = content)
    }
}
