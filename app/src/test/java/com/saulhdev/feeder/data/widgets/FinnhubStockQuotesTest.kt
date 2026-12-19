package com.saulhdev.feeder.data.widgets

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinnhubStockQuotesTest {
    @Test
    fun finnHubUsesOnlyActualTimestampedSnapshotWithoutInventedHistory() {
        val quote = parseFinnhubQuote(
            """{"c":181.25,"d":1.25,"dp":0.6944,"h":182,"l":178,"o":179.50,"pc":180,"t":1766151000}"""
        )!!
        assertEquals(STOCK_PROVIDER_FINNHUB, quote.provider)
        assertEquals(181.25, quote.price, 0.0)
        assertEquals(180.0, quote.previousClose!!, 0.0)
        assertEquals(182.0, quote.high!!, 0.0)
        assertEquals(Instant.ofEpochSecond(1766151000), quote.asOf)
        assertTrue(quote.history.isEmpty())
        assertNull(quote.volume)
        assertNull(parseFinnhubQuote("""{"c":0,"t":0}"""))
        assertNull(parseFinnhubQuote("""{"error":"invalid API key"}"""))
    }

    @Test
    fun onlyExplicitTwelveDataSelectionUsesItsSeparateSlot() {
        assertEquals("finnhub", stockProviderId(""))
        assertEquals("finnhub", stockProviderId("unknown"))
        assertEquals("finnhub", stockProviderId("finnhub"))
        assertEquals("twelve_data", stockProviderId("twelve_data"))
        assertFalse(isStockProviderKey("finnhub", "demo"))
        assertFalse(isStockProviderKey("twelve_data", "demo"))
        val twelveData = parseTwelveDataHistory(
            """{"meta":{"symbol":"AAPL","currency":"USD"},"values":[{"datetime":"2026-12-18","close":"100"}]}""",
            listOf("AAPL"),
        )
        assertEquals(STOCK_PROVIDER_TWELVE_DATA, twelveData.quotes.getValue("AAPL").provider)
    }

    @Test
    fun finnHubAndTwelveDataCreditWindowsAreIndependent() {
        val finnhub = StockCreditBudget(minuteLimit = 60, rollingDayLimit = Int.MAX_VALUE)
        val twelve = StockCreditBudget()
        repeat(10) { assertTrue(finnhub.reserve(6, 0)) }
        assertFalse(finnhub.reserve(1, 0))
        assertTrue(twelve.reserve(6, 0))
        assertFalse(twelve.reserve(3, 0))
        assertTrue(finnhub.reserve(6, 60_000))
        assertFalse(twelve.reserve(3, 59_999))
    }
}
