package com.saulhdev.feeder.ui.widgets

import com.saulhdev.feeder.data.widgets.NflGame
import com.saulhdev.feeder.data.widgets.StockQuote
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class MicroTileLayoutTest {
    private fun stock(name: String, epoch: Long?, move: Double? = null) = MicroTile(
        name, "", "", details = MicroTileDetails.Stock(epoch?.let { StockQuote(100.0, move, Instant.ofEpochSecond(it)) }, true),
    )
    private fun game(name: String, epoch: Long, scored: Boolean) = MicroTile(
        name, "", "", details = MicroTileDetails.Sports(
            NflGame(name, LocalDate.of(2026, 12, 19), Instant.ofEpochSecond(epoch), "AWY", "HME",
                if (scored) 21 else null, if (scored) 28 else null),
            noResults = false,
        ),
    )

    @Test fun recentActivityInterleavesMarketsAndSports() {
        val tiles = listOf(stock("older", 100), stock("newer", 300), stock("no data", null),
            game("upcoming", 400, false), game("posted score", 200, true))
        assertEquals(listOf("newer", "posted score", "older", "upcoming", "no data"),
            microTileRows(tiles, "recent", false).single().map { it.title })
    }

    @Test fun watchlistCanMixOrSplit() {
        val tiles = listOf(stock("A", null), stock("B", null), game("C", 400, false))
        assertEquals(listOf("A", "C", "B"), microTileRows(tiles, "watchlist", false).single().map { it.title })
        assertEquals(listOf(listOf("A", "B"), listOf("C")),
            microTileRows(tiles, "watchlist", true).map { row -> row.map { it.title } })
        assertEquals(1, microTileRows(tiles.take(2), "recent", true).size)
    }

    @Test fun largestMoversUseAbsoluteChangeWithNoInventedValues() {
        val tiles = listOf(stock("flat", 100, 0.0), stock("up", 200, 1.0), stock("down", 150, -3.0), stock("no data", null))
        assertEquals(listOf("down", "up", "flat", "no data"),
            microTileRows(tiles, "movers", false).single().map { it.title })
    }
}
