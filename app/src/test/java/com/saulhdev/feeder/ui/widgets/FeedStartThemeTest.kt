package com.saulhdev.feeder.ui.widgets

import android.app.Application
import android.view.View
import android.widget.ImageButton
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.core.view.drawToBitmap
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.entity.NeoTheme
import com.saulhdev.feeder.manager.service.styleFeedStart
import com.saulhdev.feeder.ui.pages.FeedStartButton
import com.saulhdev.feeder.ui.theme.ResolvedFeedTheme
import com.saulhdev.feeder.ui.theme.feedStartStyle
import com.saulhdev.feeder.ui.theme.resolveFeedColorScheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w400dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalMaterial3Api::class)
class FeedStartThemeTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun visibleControlsTrackPaletteAndFrostChanges() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setTheme(R.style.AppTheme)
        val overlay = activity.layoutInflater.inflate(R.layout.overlay_layout, null)
            .findViewById<ImageButton>(R.id.button_return_to_top)
        overlay.visibility = View.VISIBLE
        val label = activity.getString(R.string.back_to_top)
        assertEquals(label, overlay.contentDescription)
        val list = LazyListState(12, 24)
        val bar = TopAppBarState(-100f, -100f, -250f)
        val custom = NeoTheme.CustomTheme(R.style.AppTheme, -1, false, 0xff008866, 0, false, -1.0)
        val palettes = listOf(
            resolveFeedColorScheme(activity, NeoTheme.Light, false),
            resolveFeedColorScheme(activity, NeoTheme.DynamicSystem, true),
            resolveFeedColorScheme(activity, custom, false),
            resolveFeedColorScheme(activity, NeoTheme.SystemBlack, true),
        )
        val theme = mutableStateOf(palettes.first() to false)
        activity.setContent {
            ResolvedFeedTheme(theme.value.first, theme.value.second) { FeedStartButton(list, bar) }
        }
        val button = compose.onNodeWithContentDescription(label)
        for (palette in palettes) for (frosted in listOf(false, true)) {
            compose.runOnIdle {
                theme.value = palette to frosted
                overlay.styleFeedStart(palette, frosted)
                val exact = View.MeasureSpec.makeMeasureSpec(56, View.MeasureSpec.EXACTLY)
                overlay.measure(exact, exact)
                overlay.layout(0, 0, 56, 56)
            }
            button.assertHasClickAction().assertWidthIsEqualTo(56.dp).assertHeightIsEqualTo(56.dp)
            val style = feedStartStyle(palette, frosted)
            val fill = style.fill.toArgb()
            val icon = style.icon.toArgb()
            assertTrue(ColorUtils.calculateContrast(icon, fill) >= 4.5)
            assertEquals(56, overlay.layoutParams.width)
            assertEquals(56, overlay.layoutParams.height)
            assertEquals(24, overlay.width - overlay.paddingLeft - overlay.paddingRight)
            assertEquals(icon, overlay.imageTintList!!.defaultColor)
            val appImage = button.captureToImage().asAndroidBitmap()
            val overlayImage = compose.runOnIdle { overlay.drawToBitmap() }
            for (image in listOf(appImage, overlayImage)) {
                assertEquals(fill, image.getPixel(28, 10))
                assertEquals(if (frosted) palette.outlineVariant.toArgb() else fill, image.getPixel(28, 0))
                // Thin diagonals are antialiased. Check both arms against the actual background.
                for (arm in listOf(18..26, 29..37)) {
                    assertTrue("Missing caret at $arm", arm.any { x ->
                        (18..37).any { y -> ColorUtils.calculateContrast(image.getPixel(x, y), fill) >= 3.0 }
                    })
                }
            }
        }
        activity.finish()
    }
}
