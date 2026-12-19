package com.saulhdev.feeder.ui.widgets

import com.saulhdev.feeder.data.widgets.StockQuote
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StockTilePresentationTest {
    private val time = Instant.parse("2026-12-19T18:30:00Z")
    private val clock = DateTimeFormatter.ofPattern("HH:mm", Locale.US).withZone(ZoneOffset.UTC)

    @Test
    fun noQuoteNeverDisplaysInventedPriceOrMove() {
        val display = stockTilePresentation(null, clock, Locale.US)
        assertNull(display.price)
        assertNull(display.move)
        assertNull(display.asOf)
    }

    @Test
    fun displaysProviderPriceSignedMoveAndTimestamp() {
        val display = stockTilePresentation(StockQuote(1234.5, -1.25, time, -15.63), clock, Locale.US)
        assertEquals("1,234.50", display.price)
        assertEquals("-15.63  ·  -1.25%", display.move)
        assertEquals("18:30", display.asOf)
        assertEquals(StockDirection.DOWN, display.direction)
    }

    @Test
    fun retainsSubDollarPrecisionAndDiscardsInvalidChange() {
        val display = stockTilePresentation(StockQuote(0.0075, 0.0, time, Double.NaN), clock, Locale.US)
        assertEquals("0.0075", display.price)
        assertEquals("+0.00%", display.move)
        assertEquals(StockDirection.FLAT, display.direction)
    }
}
