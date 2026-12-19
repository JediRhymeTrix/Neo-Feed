package com.saulhdev.feeder.ui.weather

import com.saulhdev.feeder.data.weather.WeatherData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WeatherDetailsPresentationTest {
    private val data = WeatherData(
        cityName = "Fixture", temperature = 52.0, apparentTemperature = 47.0, weatherCode = 2,
        humidity = 68, windSpeed = 16.09344, precipitation = 2.54, isDay = true,
        maxTemp = 55.0, minTemp = 42.0, unit = "°F", source = "Fixture Source", rainChance = 37,
    )

    @Test fun sharedMetricLabelsSeparateProbabilityFromAmountAndKeepWindUnits() {
        val m = weatherDetailMetrics(data).toMap()
        assertEquals("10 mph", m[WeatherDetailMetric.WIND])
        assertEquals("68%", m[WeatherDetailMetric.HUMIDITY])
        assertEquals("55° / 42°", m[WeatherDetailMetric.RANGE])
        assertEquals("37%", m[WeatherDetailMetric.RAIN_CHANCE])
        assertFalse(m.getValue(WeatherDetailMetric.PRECIPITATION).contains("%"))
    }

    @Test fun missingProviderFieldsDoNotBecomeMadeUpReadings() {
        val m = weatherDetailMetrics(data.copy(precipitation = -1.0, rainChance = null, humidity = -1)).toMap()
        assertEquals("—", m[WeatherDetailMetric.PRECIPITATION])
        assertEquals("—", m[WeatherDetailMetric.HUMIDITY])
        assertFalse(m.containsKey(WeatherDetailMetric.RAIN_CHANCE))
    }
}
