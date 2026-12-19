package com.saulhdev.feeder.data.widgets

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TwelveDataStockHistoryTest {
    @Test
    fun parsesThirtyChronologicalSessionsAndPriorCloseFromDailyBars() {
        val first = LocalDate.parse("2026-09-01")
        val weekdayDates = generateSequence(first) { it.plusDays(1) }
            .filter { it.dayOfWeek.value in 1..5 }.take(31).toList()
        val rows = weekdayDates.mapIndexed { index, date ->
            """{"datetime":"$date","open":"${99+index}","high":"${102+index}",
                    "low":"${98+index}","close":"${100+index}","volume":"4294967296"}"""
        }.reversed().joinToString(",")
        val result = parseTwelveDataHistory(
            """{"meta":{"symbol":"AAPL","currency":"USD","exchange":"NASDAQ",
                "exchange_timezone":"America/New_York"},"values":[$rows],"status":"ok"}""",
            listOf("AAPL"),
        )
        val quote = result.quotes.getValue("AAPL")
        assertEquals(30, quote.history.size)
        assertEquals(weekdayDates.drop(1), quote.history.map { it.date })
        assertEquals(130.0, quote.price, 0.0)
        assertEquals(129.0, quote.previousClose!!, 0.0)
        assertEquals(1.0, quote.change!!, 0.0)
        assertEquals(100.0 / 129.0, quote.percent!!, 1e-9)
        assertEquals(132.0, quote.high!!, 0.0)
        assertEquals("USD", quote.currency)
        assertEquals("NASDAQ", quote.exchange)
        assertEquals(4294967296L, quote.volume)
        assertEquals(Instant.parse("${weekdayDates.last()}T04:00:00Z"), quote.asOf)
    }

    @Test
    fun keepsRealPartialBatchAndRecognizesProviderCooldown() {
        val result = parseTwelveDataHistory(
            """{"SHOP":{"meta":{"symbol":"SHOP","currency":"CAD","exchange":"TSX"},
                    "values":[{"datetime":"2026-12-18","close":"120","volume":"0"},
                      {"datetime":"2026-12-18","close":"99"},{"datetime":"not-a-date","close":"130"},
                      {"datetime":"2026-12-17","close":"NaN"}]},
                 "AAPL":{"status":"error","code":"429"},"TSLA":{"meta":{"symbol":"OTHER","currency":"USD"},
                    "values":[{"datetime":"2026-12-18","close":"130"}]}}""",
            listOf("SHOP", "AAPL", "TSLA"),
        )
        assertTrue(result.rateLimited)
        assertEquals(setOf("SHOP"), result.quotes.keys)
        val shop = result.quotes.getValue("SHOP")
        assertEquals("CAD", shop.currency)
        assertEquals(120.0, shop.price, 0.0)
        assertEquals(0L, shop.volume)
        assertNull(shop.previousClose)
        assertNull(shop.percent)
        assertNull(shop.open)
    }

    @Test
    fun demoIsNeverAcceptedAsLiveAndUnknownCurrencyIsNotInvented() {
        assertFalse(isTwelveDataKey(" DeMo ".trim()))
        val result = parseTwelveDataHistory(
            """{"meta":{"symbol":"AAPL"},"values":[{"datetime":"2026-12-18","close":"120"}]}""", listOf("AAPL"),
        )
        assertTrue(result.quotes.isEmpty())
        assertTrue(parseTwelveDataHistory("""{"status":"error","code":429}""", listOf("AAPL", "TSLA")).rateLimited)
    }

    @Test
    fun reservesProviderCreditsBySymbolWithRollingMinuteAndDailyCaps() {
        val minute = StockCreditBudget()
        assertTrue(minute.reserve(6, 0))
        assertFalse(minute.reserve(3, 3_000))
        assertTrue(minute.reserve(2, 3_000))
        assertFalse(minute.reserve(1, 59_999))
        assertTrue(minute.reserve(6, 60_000))

        val day = StockCreditBudget()
        repeat(133) { assertTrue(day.reserve(6, it * 60_000L)) }
        assertTrue(day.reserve(2, 133 * 60_000L))
        assertFalse(day.reserve(1, 134 * 60_000L))
        assertTrue(day.reserve(6, 24 * 60 * 60_000L))
    }
}
