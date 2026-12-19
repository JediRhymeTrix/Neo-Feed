package com.saulhdev.feeder.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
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

@Composable
fun AppTheme(
    themePref: NeoTheme,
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

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content,
    )
}
