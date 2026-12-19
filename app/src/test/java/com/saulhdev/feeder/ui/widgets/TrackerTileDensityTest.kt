package com.saulhdev.feeder.ui.widgets

import com.saulhdev.feeder.data.widgets.NflGame
import com.saulhdev.feeder.data.widgets.StockHistoryPoint
import com.saulhdev.feeder.data.widgets.StockQuote
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackerTileDensityTest {
    @Test
    fun allUnconfiguredStockModesUseSameTickerOnlyProfile() {
        val profiles = WidgetDensity.entries.map { trackerTileProfile(true, false, it, 700) }
        assertEquals(1, profiles.distinct().size)
        assertEquals(0, profiles.singleDistinct().chartSessions)
        assertEquals(0, profiles.singleDistinct().priceSp)
        assertFalse(profiles.singleDistinct().showMetadata)
    }

    @Test
    fun balancedAndRichProgressivelyAddActualHistoryThenMetadata() {
        val compact = trackerTileProfile(true, true, WidgetDensity.COMPACT, 700)
        val balanced = trackerTileProfile(true, true, WidgetDensity.BALANCED, 700)
        val rich = trackerTileProfile(true, true, WidgetDensity.RICH, 130)
        assertEquals(0, compact.chartSessions)
        assertEquals(12, balanced.chartSessions)
        assertFalse(balanced.showMetadata)
        assertEquals(20, rich.chartSessions)
        assertTrue(rich.showMetadata)
        assertTrue(rich.widthDp < 130)
    }

    @Test
    fun richStockMetadataUsesTradingDateNotSnapshotFetchTime() {
        val quote = StockQuote(12.3, null, Instant.parse("2026-12-20T00:00:00Z"),
            history = listOf(StockHistoryPoint(LocalDate.parse("2026-12-18"), 12.3)), exchange = "TSX")
        assertEquals("TSX · Dec 18", stockTileMetadata(quote, Locale.US))
        assertNull(stockTileMetadata(quote.copy(history = emptyList(), exchange = null), Locale.US))
    }

    @Test
    fun sportsUsesPostedScoreOrLocalKickoffWithNoFabricatedScore() {
        val game = NflGame("fixture", LocalDate.parse("2026-12-20"),
            Instant.parse("2026-12-20T01:15:00Z"), "DEN", "KC", null, null)
        val kickoff = sportsTileSnapshot(game, ZoneId.of("America/Denver"), Locale.US)
        assertNull(kickoff.score)
        assertEquals("Dec 19", sportsTileLines(kickoff, WidgetDensity.COMPACT, "nflverse").primary)
        assertEquals("Dec 19 · nflverse", sportsTileLines(kickoff, WidgetDensity.RICH, "nflverse").secondary)
        val score = sportsTileSnapshot(game.copy(awayScore = 24, homeScore = 17),
            ZoneId.of("America/Denver"), Locale.US)
        assertEquals(SportsTileLines("24–17", "Dec 19"), sportsTileLines(score, WidgetDensity.BALANCED, "nflverse"))
    }

    private fun <T> List<T>.singleDistinct(): T = distinct().single()
}
