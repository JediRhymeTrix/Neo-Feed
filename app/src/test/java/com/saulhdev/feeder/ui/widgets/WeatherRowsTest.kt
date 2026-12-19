package com.saulhdev.feeder.ui.widgets

import com.saulhdev.feeder.data.weather.DailyOutlook
import com.saulhdev.feeder.data.weather.HourlyWeather
import com.saulhdev.feeder.data.weather.WeatherData
import com.saulhdev.feeder.data.weather.dailyRanges
import com.saulhdev.feeder.ui.weather.WeatherDetail
import com.saulhdev.feeder.ui.weather.weatherArtSize
import com.saulhdev.feeder.ui.weather.weatherBaseline
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherRowsTest {
    private val weather = WeatherData("City", 18.0, 17.0, 1, 52, 12.0, 0.0, true, 21.0, 9.0,
        hourly = List(12) { HourlyWeather("$it:00", it.toDouble(), 1) },
        daily = listOf(DailyOutlook("2026-12-20", 21.0, 9.0, 1)))

    private fun height(row: WeatherRow) = if (row is WeatherRow.Hours) 70 else 26
    private fun rows(width: Int, budget: Int, cell: Int = 60) =
        weatherRows(weather, WeatherDetail.NOW, width, cell, budget, ::height)

    @Test fun foldedAndUnfoldedRespectOverridesAndFontScale() {
        for (width in listOf(270, 335, 336, 360, 399, 420, 680, 900)) {
            assertEquals(WeatherDetail.METRICS, weatherBaseline("auto", width, 1f).detail)
            assertEquals(WeatherDetail.FORECAST, weatherBaseline("rich", width, 1f).detail)
            assertEquals(WeatherDetail.NOW, weatherBaseline("compact", width, 1f).detail)
        }
        assertEquals(WeatherDetail.NOW, weatherBaseline("auto", 740, 1.6f).detail)
        assertEquals(WeatherDetail.NOW, weatherBaseline("auto", 230, 1f).detail)
        assertEquals(WeatherDetail.FORECAST, weatherBaseline("auto", 360, 1f, "forecast").detail)
    }

    @Test fun noViewportOrInfinityCanFundAnUpgrade() {
        assertEquals(0, weatherBudgetPx(false, 180, 900, 1f))
        assertEquals(0, weatherBudgetPx(true, 180, Int.MAX_VALUE, 1f))
        assertEquals(0, weatherBudgetPx(true, 180, 237, 1f))
        assertEquals(0, weatherBudgetPx(true, 0, 420, 1f))
        assertEquals(0, weatherBudgetPx(true, 250, 210, 1f))
        assertTrue(rows(360, Int.MAX_VALUE).isEmpty())
        assertTrue(rows(Int.MAX_VALUE, 320).isEmpty())
        assertTrue(rows(119, 320).isEmpty())
    }

    @Test fun realSpareSpaceCanEnrichTheSameNarrowCardWithoutChangingDeckHeight() {
        for (density in listOf(1f, 1.375f, 2.75f)) {
            val budget = weatherBudgetPx(true, 180, 490, density)
            val content = rows(340, budget)
            assertTrue(content.any { it is WeatherRow.Hours })
            assertTrue(180 + Math.round(10 * density) + content.sumOf(::height) <= 490)
        }
        assertEquals(410, weatherBudgetPx(true, 160, 1200, 1f))
    }

    @Test fun narrowTallUsesMultipleRowsAndRespectsLargerFonts() {
        val rows = rows(240, 300)
        assertEquals(4, (rows.first() as WeatherRow.Hours).indices.size)
        assertTrue(rows.any { it is WeatherRow.Day })
        assertTrue(rows.count { it is WeatherRow.Hours } > 1)
        assertEquals(2, (rows(240, 300, 100).first() as WeatherRow.Hours).indices.size)
        assertTrue(weatherArtSize(180, 46, 1.5f) <= 60)
    }

    @Test fun wideShortSkipsOversizedRowsAndWideTallUsesBothAxes() {
        assertEquals(listOf(WeatherRow.Day(0)), rows(480, 50))
        assertTrue(rows(480, 25).isEmpty())
        val full = rows(480, 300)
        assertEquals(8, (full.first() as WeatherRow.Hours).indices.size)
        assertTrue(WeatherRow.Metric.WIND in full)
        assertTrue(WeatherRow.Day(0) in full)
        assertEquals((0..11).toList(), full.filterIsInstance<WeatherRow.Hours>().flatMap { it.indices })
    }

    @Test fun missingOrMalformedDataCannotProduceFiller() {
        val missing = weather.copy(hourly = listOf(HourlyWeather("", Double.NaN, 0)),
            daily = listOf(DailyOutlook("invalid", 9.0, 21.0, null)), apparentAvailable = false,
            windSpeed = -1.0, humidity = -1, rainChance = 101)
        assertTrue(weatherRows(missing, WeatherDetail.NOW, 480, 60, 400, ::height).isEmpty())
    }

    @Test fun repeatedNaturalMeasurementsSettleAndNeverGrowTheNeighbor() {
        val base = 120
        for (neighbor in listOf(120, 160, 225, 360, 950)) {
            val passes = List(5) {
                val budget = weatherBudgetPx(true, base, neighbor, 1f)
                val chosen = rows(270, budget)
                assertTrue(chosen.sumOf(::height) <= minOf(420, neighbor - base))
                chosen
            }
            assertEquals(1, passes.distinct().size)
        }
        val later = weatherRows(weather, WeatherDetail.FORECAST, 480, 60, 300, ::height)
        assertEquals((6..11).toList(), (later.first() as WeatherRow.Hours).indices)
    }

    @Test fun deriveOnlyWholeLocalForecastDays() {
        val midnight = LocalDateTime.parse("2026-12-20T00:00")
        for (step in listOf(1, 3)) {
            val samples = (0..23 step step).map { midnight.plusHours(it.toLong()) to it.toDouble() }
            assertTrue(dailyRanges(samples.drop(1), step).isEmpty())
            assertEquals(samples.last().second, dailyRanges(samples, step).single().high, 0.0)
        }
    }
}
