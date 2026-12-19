package com.saulhdev.feeder.data.weather

import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherUnitsTest {
    @Test fun displayConvertsCanonicalUnits() {
        assertEquals("10 mph", formatWind(16.09344, true))
        assertEquals("16 km/h", formatWind(16.09344, false))
        assertEquals("—", formatWind(-1.0, false))
    }

    @Test fun nwsWindRangeAndCalm() {
        assertEquals("10 mph", formatWind(nwsWindKmh("5 to 15 mph"), true))
        assertEquals("0 km/h", formatWind(nwsWindKmh("Calm"), false))
        assertEquals("—", formatWind(nwsWindKmh("unknown"), true))
    }
}
