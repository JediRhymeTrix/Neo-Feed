package com.saulhdev.feeder.ui.widgets

import com.saulhdev.feeder.data.widgets.NflGame
import com.saulhdev.feeder.data.widgets.StockQuote
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal data class TrackerTileProfile(
    val widthDp: Int,
    val horizontalPaddingDp: Int,
    val priceSp: Int,
    val chartSessions: Int,
    val chartHeightDp: Int,
    val showMetadata: Boolean,
)

internal fun trackerTileProfile(
    stock: Boolean,
    hasQuote: Boolean,
    density: WidgetDensity,
    availableWidthDp: Int,
): TrackerTileProfile {
    val profile = when {
        stock && !hasQuote -> TrackerTileProfile(84, 11, 0, 0, 0, false)
        density == WidgetDensity.COMPACT -> TrackerTileProfile(116, 9, 17, 0, 0, false)
        density == WidgetDensity.BALANCED -> TrackerTileProfile(151, 11, 21, 12, 29, false)
        else -> TrackerTileProfile(188, 12, 24, 20, 37, true)
    }
    return profile.copy(
        widthDp = minOf(profile.widthDp, ((availableWidthDp.takeIf { it > 0 } ?: 360) - 20).coerceAtLeast(48)),
        chartSessions = if (stock) profile.chartSessions else 0,
        chartHeightDp = if (stock) profile.chartHeightDp else 0,
    )
}

internal fun stockTileMove(
    quote: StockQuote,
    formattedMove: String?,
    density: WidgetDensity,
    locale: Locale = Locale.getDefault(),
): String? {
    if (density != WidgetDensity.COMPACT) return formattedMove
    val percent = quote.percent?.takeIf(Double::isFinite) ?: return formattedMove
    return String.format(locale, "%+.2f%%", if (percent == 0.0) 0.0 else percent)
}

internal fun stockTileMetadata(
    quote: StockQuote,
    locale: Locale = Locale.getDefault(),
    zone: ZoneId = ZoneId.systemDefault(),
): String? = listOfNotNull(
    quote.exchange,
    quote.history.lastOrNull()?.date?.format(DateTimeFormatter.ofPattern("MMM d", locale))
        ?: quote.asOf.atZone(zone).format(DateTimeFormatter.ofPattern("MMM d", locale)),
).joinToString(" · ").ifBlank { null }

internal data class SportsTileSnapshot(
    val score: String?,
    val gameTime: String?,
    val shortDate: String,
)

internal fun sportsTileSnapshot(
    game: NflGame,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): SportsTileSnapshot {
    val kickoff = game.kickoff?.atZone(zone)
    val score = if (game.scored) "${game.awayScore}–${game.homeScore}" else null
    return SportsTileSnapshot(
        score = score,
        gameTime = kickoff?.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)),
        shortDate = (kickoff?.toLocalDate() ?: game.date).format(DateTimeFormatter.ofPattern("MMM d", locale)),
    )
}

internal data class SportsTileLines(val primary: String, val secondary: String?)

internal fun sportsTileLines(snapshot: SportsTileSnapshot, density: WidgetDensity, source: String): SportsTileLines =
    when (density) {
        WidgetDensity.COMPACT -> SportsTileLines(snapshot.score ?: snapshot.shortDate, null)
        WidgetDensity.BALANCED -> SportsTileLines(
            snapshot.score ?: listOfNotNull(snapshot.shortDate, snapshot.gameTime).joinToString(" · "),
            snapshot.shortDate.takeIf { snapshot.score != null },
        )
        WidgetDensity.RICH -> {
            val primary = snapshot.score ?: snapshot.gameTime ?: snapshot.shortDate
            val caption = if (primary == snapshot.shortDate) source else "${snapshot.shortDate} · $source"
            SportsTileLines(primary, caption)
        }
    }


/** A single scrolling row gets the widest natural card; separate and grid layouts do not. */
internal fun uniformTrackerWidth(widthsDp: Collection<Int>, grid: Boolean, separate: Boolean): Int? =
    if (grid || separate) null else widthsDp.maxOrNull()

/** Do not squeeze intervals, ticker labels or readable text just to fit another column. */
internal fun trackerGridColumns(widthDp: Int, naturalWidthsDp: Collection<Int>): Int {
    val cell = (naturalWidthsDp.maxOrNull() ?: 120).coerceAtLeast(96)
    val available = (widthDp - 24).coerceAtLeast(1)
    return ((available + 8) / (cell + 8)).coerceIn(1, 3)
}
