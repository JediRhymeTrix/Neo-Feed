package com.saulhdev.feeder.data.weather

import com.saulhdev.feeder.ui.weather.WeatherDetail
import com.saulhdev.feeder.ui.weather.weatherCardLayout
import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherCardLayoutTest {
    @Test fun adaptiveDegradesToCurrentOnShallowWindow() {
        assertEquals(WeatherDetail.NOW, weatherCardLayout("auto", "auto", 720, 440, 1f).detail)
    }

    @Test fun adaptiveKeepsMetricsOnNarrowOrLargeText() {
        assertEquals(WeatherDetail.METRICS, weatherCardLayout("auto", "auto", 320, 740, 1f).detail)
        assertEquals(WeatherDetail.METRICS, weatherCardLayout("auto", "auto", 700, 840, 1.5f).detail)
    }

    @Test fun typicalPhoneGetsHourlyParity() {
        assertEquals(WeatherDetail.FORECAST, weatherCardLayout("auto", "auto", 360, 750, 1f).detail)
    }

    @Test fun heightAndComplexityAreIndependent() {
        val compactFull = weatherCardLayout("forecast", "short", 320, 430, 1f)
        assertEquals(10, compactFull.paddingDp)
        assertEquals(WeatherDetail.FORECAST, compactFull.detail)
        val roomyCurrent = weatherCardLayout("now", "roomy", 700, 830, 1f)
        assertEquals(20, roomyCurrent.paddingDp)
        assertEquals(WeatherDetail.NOW, roomyCurrent.detail)
    }
}
