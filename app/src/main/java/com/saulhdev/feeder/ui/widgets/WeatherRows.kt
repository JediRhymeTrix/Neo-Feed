package com.saulhdev.feeder.ui.widgets

import com.saulhdev.feeder.data.weather.WeatherData
import com.saulhdev.feeder.ui.weather.WeatherDetail
import java.time.LocalDate

internal sealed interface WeatherRow {
    data class Hours(val indices: List<Int>) : WeatherRow
    data class Day(val index: Int) : WeatherRow
    enum class Metric : WeatherRow { FEELS, WIND, HUMIDITY, RAIN, AMOUNT }
}

/** Width sets the batch size. Only whole rows measured at that width spend the pixel budget. */
internal fun weatherRows(
    data: WeatherData, detail: WeatherDetail, widthPx: Int, cellPx: Int, budgetPx: Int,
    measure: (WeatherRow) -> Int,
): List<WeatherRow> {
    // Require room for two readable periods even if a single metric would fit.
    if (widthPx !in 1 until Int.MAX_VALUE || cellPx <= 0 || widthPx / cellPx < 2 ||
        budgetPx !in 1 until Int.MAX_VALUE) return emptyList()
    val columns = (widthPx / cellPx).coerceAtMost(8)
    val hours = data.hourly.indices
        .drop(if (detail == WeatherDetail.FORECAST) 6 else 0)
        .filter { data.hourly[it].run { time.isNotBlank() && temperature.isFinite() } }
        .take(16).chunked(columns).map { WeatherRow.Hours(it) }
    val candidates = buildList<WeatherRow> {
        hours.firstOrNull()?.let { add(it) }
        data.daily.take(3).forEachIndexed { index, day ->
            if (day.high.isFinite() && day.low.isFinite() && day.low <= day.high &&
                runCatching { LocalDate.parse(day.date) }.isSuccess) add(WeatherRow.Day(index))
        }
        if (detail == WeatherDetail.NOW) {
            if (data.apparentAvailable && data.apparentTemperature.isFinite()) add(WeatherRow.Metric.FEELS)
            if (data.windSpeed.isFinite() && data.windSpeed >= 0) add(WeatherRow.Metric.WIND)
            if (data.humidity in 0..100) add(WeatherRow.Metric.HUMIDITY)
        }
        if (detail != WeatherDetail.FORECAST && data.rainChance?.let { it in 0..100 } == true)
            add(WeatherRow.Metric.RAIN)
        if (data.precipitation.isFinite() && data.precipitation > 0) add(WeatherRow.Metric.AMOUNT)
        addAll(hours.drop(1))
    }
    var left = budgetPx
    var hoursFull = false
    return candidates.filter { row ->
        if (left <= 0 || (row is WeatherRow.Hours && hoursFull)) return@filter false
        val height = measure(row)
        val fits = height in 1..left
        if (fits) left -= height else if (row is WeatherRow.Hours) hoursFull = true
        fits
    }.sortedBy { if (it is WeatherRow.Hours) 0 else 1 }
}
