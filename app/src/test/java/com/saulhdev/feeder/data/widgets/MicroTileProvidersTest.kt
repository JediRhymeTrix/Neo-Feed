package com.saulhdev.feeder.data.widgets

import java.io.StringReader
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class MicroTileProvidersTest {
    @Test fun picksRegionalTeamsAndFiltersSchedule() {
        assertEquals(listOf("DEN"), MicroTileDefaults.nflTeams("Aurora, Colorado"))
        val input = """
            game_id,gameday,gametime,away_team,home_team,away_score,home_score,extra
            g1,2026-12-20,16:25,BUF,DEN,,,"a field, with a comma"
            g2,2026-12-18,20:15,DEN,LV,31,20,posted
            g3,2026-12-20,13:00,SF,SEA,,,
        """.trimIndent()
        val games = parseNflSchedule(StringReader(input), setOf("DEN"), Instant.parse("2026-12-19T20:00:00Z"))
        assertEquals(listOf("g1"), games.upcoming.map { it.id })
        assertEquals(Instant.parse("2026-12-20T21:25:00Z"), games.upcoming.single().kickoff)
        assertEquals(31, games.recent.single().awayScore)
    }
}
