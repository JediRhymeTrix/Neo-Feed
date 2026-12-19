package com.saulhdev.feeder.ui.theme

import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import com.materialkolor.PaletteStyle
import com.saulhdev.feeder.data.entity.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedPaletteTest {
    private val custom = NeoTheme.CustomTheme(
        resId = 0,
        nightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        dynamicColor = false,
        seedColor = 0xffaf1854L,
        paletteStyle = PaletteStyle.TonalSpot.ordinal,
        blackOnDark = false,
        contrast = 0.0,
    )

    @Test
    fun forcedModesOverrideSystemAndFollowSystemTracksIt() {
        assertTrue(resolveFeedDarkMode(custom.copy(nightMode = AppCompatDelegate.MODE_NIGHT_YES), false))
        assertFalse(resolveFeedDarkMode(custom.copy(nightMode = AppCompatDelegate.MODE_NIGHT_NO), true))
        assertTrue(resolveFeedDarkMode(custom, true))
        assertFalse(resolveFeedDarkMode(custom, false))
    }

    @Test
    fun launcherModeIsOptInAndFallsBackWhenMissing() {
        val light = custom.copy(nightMode = AppCompatDelegate.MODE_NIGHT_NO)
        assertFalse(resolveOverlayDarkMode(light, true, false, Configuration.UI_MODE_NIGHT_YES))
        assertTrue(resolveOverlayDarkMode(light, false, true, Configuration.UI_MODE_NIGHT_YES))
        assertFalse(resolveOverlayDarkMode(light, true, true, Configuration.UI_MODE_NIGHT_NO))
        assertTrue(resolveOverlayDarkMode(light, true, true, Configuration.UI_MODE_NIGHT_UNDEFINED))
    }

    @Test
    fun customSeedAndContrastReachTheSharedPalette() {
        val baseline = resolveSeedColorScheme(custom, false)
        val green = resolveSeedColorScheme(custom.copy(seedColor = 0xff176f39L), false)
        val contrast = resolveSeedColorScheme(custom.copy(contrast = 1.0), false)
        assertNotEquals(baseline.primary, green.primary)
        assertNotEquals(baseline.primary, contrast.primary)
        assertEquals(baseline.primary, resolveSeedColorScheme(custom, false).primary)
    }
}
