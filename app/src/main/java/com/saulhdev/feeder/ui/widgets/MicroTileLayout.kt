package com.saulhdev.feeder.ui.widgets

import java.time.ZoneId
import kotlin.math.abs

private val leagueZone = ZoneId.of("America/New_York")

private val MicroTile.isStock: Boolean
    get() = details is MicroTileDetails.Stock

private fun MicroTile.activityMillis(): Long? = when (val d = details) {
    is MicroTileDetails.Stock -> d.quote?.asOf?.toEpochMilli()
    is MicroTileDetails.Sports -> d.game?.takeIf { it.scored }?.let { game ->
        (game.kickoff ?: game.date.atStartOfDay(leagueZone).toInstant()).toEpochMilli()
    }
}

private fun MicroTile.upcomingMillis(): Long? = (details as? MicroTileDetails.Sports)?.game
    ?.takeUnless { it.scored }?.let { (it.kickoff ?: it.date.atStartOfDay(leagueZone).toInstant()).toEpochMilli() }

internal fun microTileRows(tiles: List<MicroTile>, sort: String, separate: Boolean): List<List<MicroTile>> {
    val (stocks, sports) = tiles.partition { it.isStock }
    fun mixed(left: List<MicroTile>, right: List<MicroTile>) = buildList {
        repeat(maxOf(left.size, right.size)) { at ->
            left.getOrNull(at)?.let(::add)
            right.getOrNull(at)?.let(::add)
        }
    }
    fun ordered(row: List<MicroTile>) = when (sort) {
        "watchlist" -> row
        "movers" -> row.sortedByDescending { tile ->
            (tile.details as? MicroTileDetails.Stock)?.quote?.percent?.takeIf { it.isFinite() }?.let(::abs) ?: -1.0
        }
        else -> row.sortedWith(
            compareByDescending<MicroTile> { it.activityMillis() ?: Long.MIN_VALUE }
                .thenBy { it.upcomingMillis() ?: Long.MAX_VALUE },
        )
    }
    return if (separate) listOf(stocks, sports).filter { it.isNotEmpty() }.map(::ordered)
        else listOf(ordered(mixed(stocks, sports))).filter { it.isNotEmpty() }
}
