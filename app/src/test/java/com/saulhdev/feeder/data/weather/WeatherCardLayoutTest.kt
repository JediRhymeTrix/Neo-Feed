package com.saulhdev.feeder.data.weather

import com.saulhdev.feeder.ui.weather.WeatherDetail
import com.saulhdev.feeder.ui.weather.weatherCardLayout
import com.saulhdev.feeder.ui.widgets.WidgetDensity
import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherCardLayoutTest {
    @Test fun sharedCompactKeepsOnlyCurrentWeather() {
        val layout = weatherCardLayout("auto", "auto", WidgetDensity.COMPACT)
        assertEquals(WeatherDetail.NOW, layout.detail)
        assertEquals(10, layout.paddingDp)
    }

    @Test fun sharedBalancedShowsMetrics() {
        val layout = weatherCardLayout("auto", "auto", WidgetDensity.BALANCED)
        assertEquals(WeatherDetail.METRICS, layout.detail)
        assertEquals(16, layout.paddingDp)
    }

    @Test fun sharedRichShowsFullForecast() {
        val layout = weatherCardLayout("auto", "auto", WidgetDensity.RICH)
        assertEquals(WeatherDetail.FORECAST, layout.detail)
        assertEquals(20, layout.paddingDp)
    }

    @Test fun explicitHeightAndComplexityRemainIndependent() {
        val compactFull = weatherCardLayout("forecast", "short", WidgetDensity.RICH)
        assertEquals(10, compactFull.paddingDp)
        assertEquals(WeatherDetail.FORECAST, compactFull.detail)
        val roomyCurrent = weatherCardLayout("now", "roomy", WidgetDensity.COMPACT)
        assertEquals(20, roomyCurrent.paddingDp)
        assertEquals(WeatherDetail.NOW, roomyCurrent.detail)
        assertEquals(WeatherDetail.NOW, weatherCardLayout("auto", "roomy", WidgetDensity.COMPACT).detail)
        assertEquals(10, weatherCardLayout("forecast", "auto", WidgetDensity.COMPACT).paddingDp)
    }
}
