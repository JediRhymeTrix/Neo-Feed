package com.saulhdev.feeder.ui.weather

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherCardGeometryTest {
    @Test fun usesTheActualLaneAndNeverReservesAnEmptySupportingColumn() {
        assertFalse(useWideWeatherCard(429, 1f, true))
        assertTrue(useWideWeatherCard(430, 1f, true))
        assertFalse(useWideWeatherCard(780, 1f, false))
        assertFalse(useWideWeatherCard(0, 1f, true))
    }

    @Test fun largerFontsGetMoreWidthOrKeepOneReadableColumn() {
        assertFalse(useWideWeatherCard(450, 1.2f, true))
        assertTrue(useWideWeatherCard(520, 1.2f, true))
        assertFalse(useWideWeatherCard(800, 1.45f, true))
    }
}
