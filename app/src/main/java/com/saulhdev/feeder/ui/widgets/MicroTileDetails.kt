package com.saulhdev.feeder.ui.widgets

import android.content.Context
import android.view.View
import androidx.compose.material3.ColorScheme
import com.saulhdev.feeder.MainActivity
import com.saulhdev.feeder.ui.navigation.Routes
import com.saulhdev.feeder.ui.weather.showFeedDetailsDialog
import com.saulhdev.feeder.utils.extensions.safeStartActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.widgets.NflGame
import com.saulhdev.feeder.data.widgets.StockQuote
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal sealed interface MicroTileDetails {
    data class Stock(val quote: StockQuote?, val hasKey: Boolean?, val provider: String = quote?.provider ?: "finnhub") : MicroTileDetails
    data class Sports(val game: NflGame?, val noResults: Boolean) : MicroTileDetails
}

internal fun showMicroTileDetails(
    context: Context, tile: MicroTile, palette: ColorScheme, frosted: Boolean, anchor: View? = null,
) {
    val details = tile.details
    if (details is MicroTileDetails.Stock) {
        showFeedDetailsDialog(context, { palette }, { frosted }, anchor) { close ->
            StockDetailsContent(tile.title, details.quote, details.hasKey, tile = tile, onConfigure = {
                close()
                context.safeStartActivity(MainActivity.navigateIntent(context, Routes.SETTINGS))
            }, onClose = close)
        }
        return
    }
    val message = buildList {
        fun line(id: Int, value: String) = add(context.getString(id, value))
        val locale = Locale.getDefault()
        val dateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale).withZone(ZoneId.systemDefault())
        if (details is MicroTileDetails.Sports) {
            val game = details.game
            if (game == null) {
                add(context.getString(if (details.noResults) R.string.micro_details_nfl_unavailable
                    else R.string.micro_details_nfl_schedule))
            } else {
                val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
                line(R.string.micro_details_nfl_date, date.format(game.date))
                if (game.kickoff == null) add(context.getString(R.string.micro_details_nfl_kickoff_tbd))
                else line(R.string.micro_details_nfl_kickoff, dateTime.format(game.kickoff))
                add("")
                if (game.scored) {
                    add(context.getString(R.string.micro_details_nfl_posted))
                    add(context.getString(R.string.micro_details_nfl_away, game.away, game.awayScore))
                    add(context.getString(R.string.micro_details_nfl_home, game.home, game.homeScore))
                } else add(context.getString(R.string.micro_details_nfl_no_score))
            }
            add("")
            add(context.getString(R.string.micro_details_nfl_source))
        }
    }.joinToString("\n")
    showFeedDetailsDialog(context, { palette }, { frosted }, anchor) { close ->
        val color = MaterialTheme.colorScheme
        val height = (LocalConfiguration.current.screenHeightDp.coerceAtLeast(210) * .84f).dp
        Surface(color = color.surfaceContainerHigh, contentColor = color.onSurface,
            shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.heightIn(max = height).padding(18.dp)) {
                Text(tile.title, style = MaterialTheme.typography.titleLarge)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                    Text(message, style = MaterialTheme.typography.bodyMedium)
                    WidgetUpdate(tile.updated, tile.fetched, sportsSource(
                        (details as MicroTileDetails.Sports).game, tile.title), tile.refreshStatus())
                }
                Row(Modifier.align(Alignment.End)) {
                    TextButton(onClick = close) { Text(stringResource(R.string.micro_details_done)) }
                }
            }
        }
    }
}

internal fun MicroTile.refreshStatus(): String? = when {
    !failed -> null
    updated > 0 -> "Refresh failed · showing cached data"
    else -> "Refresh failed"
}
