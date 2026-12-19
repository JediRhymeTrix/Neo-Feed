package com.saulhdev.feeder.ui.widgets

import com.saulhdev.feeder.data.widgets.StockQuote
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class StockDirection { UP, DOWN, FLAT }

internal data class StockTilePresentation(
    val price: String?,
    val move: String?,
    val asOf: String?,
    val direction: StockDirection,
)

internal fun stockTilePresentation(
    quote: StockQuote?,
    clock: DateTimeFormatter,
    locale: Locale = Locale.getDefault(),
): StockTilePresentation {
    if (quote == null) return StockTilePresentation(null, null, null, StockDirection.FLAT)
    val change = quote.change?.takeIf { it.isFinite() }
    val percent = quote.percent?.takeIf { it.isFinite() }
    val signedMove = percent?.takeUnless { it == 0.0 } ?: change ?: 0.0
    val direction = when {
        signedMove > 0.0 -> StockDirection.UP
        signedMove < 0.0 -> StockDirection.DOWN
        else -> StockDirection.FLAT
    }
    val move = listOfNotNull(
        change?.let { String.format(locale, "%+.2f", if (it == 0.0) 0.0 else it) },
        percent?.let { String.format(locale, "%+.2f%%", if (it == 0.0) 0.0 else it) },
    ).joinToString("  ·  ").ifEmpty { null }

    return StockTilePresentation(
        formatStockPrice(quote.price, locale),
        move, clock.format(quote.asOf), direction,
    )
}

internal fun formatStockPrice(price: Double, locale: Locale = Locale.getDefault()): String =
    String.format(locale, if (price < 1.0) "%.4f" else "%,.2f", price)
