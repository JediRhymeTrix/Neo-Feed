package com.saulhdev.feeder.ui.widgets

import android.app.Activity
import android.app.Application
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.toArgb
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.weather.DailyOutlook
import com.saulhdev.feeder.data.weather.HourlyWeather
import com.saulhdev.feeder.data.weather.WeatherData
import com.saulhdev.feeder.data.weather.WeatherState
import com.saulhdev.feeder.ui.weather.OverlayWeatherCard
import com.saulhdev.feeder.ui.weather.WeatherDialogHelper
import com.saulhdev.feeder.ui.weather.WeatherHost
import com.saulhdev.feeder.ui.weather.weatherBaseline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "mdpi")
class WeatherHostParityTest {
    private val data = WeatherData("Kyoto", 22.0, 21.0, 2, 48, 14.0, 0.0, true, 24.0, 15.0,
        hourly = List(12) { HourlyWeather("$it:00", it.toDouble(), 1) },
        daily = listOf(DailyOutlook("2026-12-20", 21.0, 9.0, 1)))

    private fun View.resize(width: Int) {
        measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun View.contents(): List<View> = when (this) {
        is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).contents() }
        else -> listOf(this)
    }

    private fun View.labels() = contents().filterIsInstance<TextView>().map {
        listOf(it.text.toString(), it.textSize, it.currentTextColor, it.typeface?.style, it.width, it.height)
    }

    @Test fun aWideCardCanFitHoursInsideTheExistingHeroHeight() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.AppTheme)
        val app = WeatherHost(activity) {}
        val launcher = LayoutInflater.from(activity).inflate(R.layout.widget_weather_header, null) as FrameLayout
        val renderer = OverlayWeatherCard(launcher, {}, {})
        val state = WeatherState.Success(data.copy(cityName = "Long location name near the river ".repeat(5),
            temperature = -32.0, humidity = -1, windSpeed = -1.0, weatherCode = 95))
        val colors = darkColorScheme()
        val width = 480
        for ((host, card) in listOf(app to app.renderer, launcher to renderer)) {
            card.bind(true, false, state, colors, weatherBaseline("balanced", width, 1f), width, 1f)
            host.resize(width)
            val height = host.height
            assertEquals(1, host.contents().count { it is ImageView })
            card.bind(true, false, state, colors, weatherBaseline("auto", width, 1f), width, 1f)
            host.resize(width)
            assertTrue(host.contents().count { it is ImageView } > 1)
            assertEquals(height, host.height)
        }
        assertEquals(app.labels(), launcher.labels())
        activity.finish()
    }

    @Test fun sameSpaceSameWeatherAcrossResizes() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.AppTheme)
        for (colors in listOf(lightColorScheme(), darkColorScheme())) {
            var opened = 0
            fun details() {
                val dialog = WeatherDialogHelper.showDetails(activity, { WeatherState.Success(data) }, { colors }, { false })
                assertTrue(dialog?.isShowing == true)
                dialog?.dismiss()
                opened++
            }
            val app = WeatherHost(activity, ::details)
            val launcher = LayoutInflater.from(activity).inflate(R.layout.widget_weather_header, null) as FrameLayout
            val renderer = OverlayWeatherCard(launcher, { details() }, {})
            val appExtra = WeatherOutlook(activity)
            val overlayExtra = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
            }
            val extras = NativeDeckExtras(overlayExtra, LinearLayout(activity), ::details, { _, _ -> })
            for (width in listOf(360, 222, 330, 660, 360)) {
                val base = weatherBaseline("auto", width, 1f)
                val state = WeatherState.Success(data)
                app.renderer.bind(true, false, state, colors, base, width, 1f)
                renderer.bind(true, false, state, colors, base, width, 1f)
                app.resize(width)
                launcher.resize(width)
                assertEquals(app.height, launcher.height)
                assertEquals(app.labels(), launcher.labels())
                assertTrue(app.labels().none { it.first() == activity.getString(R.string.weather_forecast_hourly) })
                for (host in listOf(app, launcher)) {
                    val images = host.contents().filterIsInstance<ImageView>()
                    if (width == 360) assertEquals(1, images.size)
                    val art = images.first()
                    assertTrue(art.drawable != null && art.imageTintList == null && art.colorFilter == null)
                    assertTrue(host.labels().any { it[0] == data.cityName && it[2] == colors.onSurface.toArgb() })
                }
                val balanced = WeatherHost(activity) {}
                balanced.renderer.bind(true, false, state, colors, weatherBaseline("balanced", width, 1f), width, 1f)
                balanced.resize(width)
                if (width >= 270) assertEquals(balanced.height, app.height)
                val original = app.height
                for (gap in listOf(0, 52, 240, 300, 52, 0)) {
                    val paired = gap > 0
                    val resized = weatherBaseline("auto", width, 1f, paired = paired)
                    app.renderer.bind(true, false, state, colors, resized, width, 1f)
                    renderer.bind(true, false, state, colors, resized, width, 1f)
                    app.resize(width)
                    launcher.resize(width)
                    assertEquals(app.labels(), launcher.labels())
                    val neighbor = original + gap
                    val budget = weatherBudgetPx(paired, original, neighbor, 1f)
                    appExtra.bind(data, resized.detail, colors, width, budget, 1f, ::details)
                    extras.update(decideWideDeckExpansion(paired, original, neighbor), gap,
                        data.takeIf { budget > 0 }, resized.detail, emptyList(), width, budget, 0, colors, 1f)
                    assertEquals(appExtra.visibility, overlayExtra.visibility)
                    if (gap < 60) {
                        assertEquals(View.GONE, appExtra.visibility)
                    } else {
                        assertEquals(View.VISIBLE, appExtra.visibility)
                        appExtra.resize(width)
                        overlayExtra.resize(width + 24)
                        assertEquals(appExtra.labels(), overlayExtra.labels())
                        assertTrue(appExtra.contents().any { it is ImageView })
                        assertEquals(appExtra.height + WIDGET_DECK_GAP_DP, overlayExtra.height)
                        assertTrue(original + overlayExtra.height <= neighbor)
                    }
                    assertEquals(original, app.height)
                    assertEquals(original, launcher.height)
                }
            }
            assertTrue(app.performClick())
            assertTrue(launcher.performClick())
            assertEquals(2, opened)
        }
        activity.finish()
    }
}
