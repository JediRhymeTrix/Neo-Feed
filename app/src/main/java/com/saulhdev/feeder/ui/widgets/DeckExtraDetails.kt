package com.saulhdev.feeder.ui.widgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.saulhdev.feeder.R
import com.saulhdev.feeder.ui.theme.LocalFrostedFeed
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun DeckStockExtra(tile: MicroTile, baseline: WidgetDensity, chart: Boolean) {
    val quote = (tile.details as? MicroTileDetails.Stock)?.quote ?: return
    val baselineSessions = when (baseline) {
        WidgetDensity.COMPACT -> 0
        WidgetDensity.BALANCED -> 12
        WidgetDensity.RICH -> 20
    }
    val history = quote.history.takeLast(28)
    val showChart = chart && history.size >= 2 && history.size > baselineSessions
    if (chart && !showChart) return
    val sessionStats = listOfNotNull(
        quote.open?.takeIf { it.isFinite() && it > 0 }?.let { value ->
            stringResource(R.string.deck_tracker_open, formatStockPrice(value), quote.currency)
        },
        quote.high?.takeIf { it.isFinite() && it > 0 }?.let { value ->
            stringResource(R.string.deck_tracker_high, formatStockPrice(value), quote.currency)
        },
        quote.low?.takeIf { it.isFinite() && it > 0 }?.let { value ->
            stringResource(R.string.deck_tracker_low, formatStockPrice(value), quote.currency)
        },
    )
    if (!showChart && sessionStats.isEmpty()) return
    val title = if (showChart) stringResource(R.string.deck_tracker_sessions, tile.title, history.size)
        else tile.title
    TrackerExtraPanel(tile, title) {
        val colors = MaterialTheme.colorScheme
        val secondary = colors.onSurfaceVariant
        if (showChart) {
            val direction = tile.stock?.direction ?: StockDirection.FLAT
            val tint = movementColor(direction, colors.surfaceContainerHigh.toArgb(), secondary.toArgb())
            AndroidView(factory = ::StockHistoryChart, modifier = Modifier.fillMaxWidth().height(32.dp),
                update = { it.bind(history, tint) })
        }
        if (sessionStats.isNotEmpty()) {
            Text(sessionStats.joinToString("  ·  "), style = MaterialTheme.typography.labelSmall, color = secondary)
        }
    }
}

@Composable
internal fun DeckSportsExtra(tile: MicroTile) {
    val game = (tile.details as? MicroTileDetails.Sports)?.game ?: return
    val formatted = remember(game) {
        val kickoff = game.kickoff?.atZone(ZoneId.systemDefault())
        kickoff?.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
            ?: game.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
    val status = if (game.scored) stringResource(R.string.deck_tracker_game_score,
        game.away, game.awayScore.toString(), game.home, game.homeScore.toString())
        else stringResource(R.string.deck_tracker_game_matchup, game.away, game.home)
    TrackerExtraPanel(tile, status) {
        Text(formatted, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TrackerExtraPanel(tile: MicroTile, title: String, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val palette = MaterialTheme.colorScheme
    val frosted = LocalFrostedFeed.current
    Surface(
        onClick = { showMicroTileDetails(context, tile, palette, frosted) },
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = palette.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium)
            content()
        }
    }
}
