package com.saulhdev.feeder.ui.widgets

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.WindowManager
import androidx.appcompat.view.ContextThemeWrapper
import com.google.android.libraries.gsa.d.a.DialogListeners
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.widgets.NflGame
import com.saulhdev.feeder.data.widgets.StockQuote
import com.saulhdev.feeder.manager.service.OverlayView
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal sealed interface MicroTileDetails {
    data class Stock(val quote: StockQuote?, val hasKey: Boolean?) : MicroTileDetails
    data class Sports(val game: NflGame?, val noResults: Boolean) : MicroTileDetails
}

internal fun showMicroTileDetails(context: Context, tile: MicroTile, anchor: View? = null) {
    val themed = ContextThemeWrapper(context, R.style.AppTheme)
    val message = buildList {
        fun line(id: Int, value: String) = add(context.getString(id, value))
        val locale = Locale.getDefault()
        val dateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale).withZone(ZoneId.systemDefault())
        when (val details = tile.details) {
            is MicroTileDetails.Stock -> {
                val quote = details.quote
                if (quote == null) {
                    add(context.getString(if (details.hasKey == true) R.string.micro_details_stock_unavailable
                        else R.string.micro_details_stock_setup))
                } else {
                    val presentation = stockTilePresentation(quote, dateTime, locale)
                    fun price(value: Double) = String.format(locale,
                        if (value < 1.0) "%.4f" else "%,.2f", value)
                    presentation.price?.let { line(R.string.micro_details_stock_price, it) }
                    presentation.move?.let { line(R.string.micro_details_stock_change, it) }
                    quote.previousClose?.let { line(R.string.micro_details_stock_prev_close, price(it)) }
                    quote.open?.let { line(R.string.micro_details_stock_open, price(it)) }
                    quote.high?.let { line(R.string.micro_details_stock_high, price(it)) }
                    quote.low?.let { line(R.string.micro_details_stock_low, price(it)) }
                    add("")
                    presentation.asOf?.let { line(R.string.micro_stock_source_time, it) }
                    add(context.getString(R.string.micro_details_stock_snapshot))
                }
            }
            is MicroTileDetails.Sports -> {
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
        }
        Unit
    }.joinToString("\n")
    val builder = MaterialAlertDialogBuilder(themed)
        .setTitle(tile.title)
        .setMessage(message)
        .setPositiveButton(R.string.micro_details_done, null)
        .setNeutralButton(if (tile.details is MicroTileDetails.Stock) R.string.micro_details_open_yahoo
            else R.string.micro_details_open_nfl) { _, _ ->
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(tile.url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    showWidgetDialog(context, anchor, builder.create())
}

internal fun showWidgetDialog(context: Context, anchor: View?, dialog: Dialog) {
    val overlay = context as? OverlayView
    val token = anchor?.windowToken ?: overlay?.window?.attributes?.token ?: overlay?.windowView?.windowToken
    if (overlay != null && token == null) return
    if (token != null) dialog.window?.let { window ->
        val attrs = window.attributes
        attrs.token = token
        attrs.type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL
        window.attributes = attrs
    }
    if (context is DialogListeners) {
        dialog.setOnShowListener(context)
        dialog.setOnDismissListener(context)
    }
    try {
        dialog.show()
    } catch (_: WindowManager.BadTokenException) {
        // The launcher can detach between a tap and the panel attaching.
    }
}
