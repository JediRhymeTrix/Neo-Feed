package com.saulhdev.feeder.ui.widgets

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.widgets.StockQuote
import java.text.NumberFormat
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StockDetailsContent(
    symbol: String,
    quote: StockQuote?,
    hasKey: Boolean?,
    tile: MicroTile,
    onConfigure: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val height = (LocalConfiguration.current.screenHeightDp.coerceAtLeast(210) * .84f).dp
    val day = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    Surface(color = palette.surfaceContainerHigh, contentColor = palette.onSurface, shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.heightIn(max = height).padding(horizontal = 18.dp, vertical = 10.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                Text(symbol, style = MaterialTheme.typography.titleLarge)
                if (quote == null) {
                    if (hasKey == true) Text(stringResource(R.string.stock_data_unavailable),
                        Modifier.padding(top = 8.dp), color = palette.onSurfaceVariant)
                } else {
                    val usingHistory = quote.provider == "twelve_data"
                    val displayTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                        .withZone(ZoneId.systemDefault())
                    val data = stockTilePresentation(quote, displayTime)
                    val trend = movementColor(data.direction, palette.surfaceContainerHigh.toArgb(), palette.onSurfaceVariant.toArgb())
                    Text(stringResource(R.string.stock_currency_price, data.price.orEmpty(), quote.currency),
                        style = MaterialTheme.typography.headlineMedium)
                    data.move?.let { Text(it, color = androidx.compose.ui.graphics.Color(trend), style = MaterialTheme.typography.titleSmall) }
                    quote.exchange?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = palette.onSurfaceVariant) }
                    if (quote.history.size >= 2) {
                        var range by remember(quote) { mutableIntStateOf(30) }
                        val series = remember(quote, range) { quote.history.takeLast(range) }
                        var cursor by remember(series) { mutableIntStateOf(series.lastIndex) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(range == 5, { range = 5 }, { Text(stringResource(R.string.stock_range_5)) })
                            FilterChip(range == 30, { range = 30 }, { Text(stringResource(R.string.stock_range_30)) })
                        }
                        val point = series[cursor]
                        val readout = stringResource(R.string.stock_chart_point, day.format(point.date),
                            formatStockPrice(point.close), quote.currency)
                        AndroidView(factory = ::StockHistoryChart, modifier = Modifier.fillMaxWidth().height(118.dp),
                            update = { chart ->
                                chart.contentDescription = readout
                                chart.bind(series, trend, cursor) { cursor = it }
                            })
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(day.format(series.first().date), style = MaterialTheme.typography.labelSmall)
                            Text(day.format(series.last().date), style = MaterialTheme.typography.labelSmall)
                        }
                        Text(readout, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.labelMedium)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOfNotNull(
                            quote.open?.let { R.string.micro_details_stock_open to formatStockPrice(it) },
                            quote.high?.let { R.string.micro_details_stock_high to formatStockPrice(it) },
                            quote.low?.let { R.string.micro_details_stock_low to formatStockPrice(it) },
                            quote.previousClose?.let { R.string.micro_details_stock_prev_close to formatStockPrice(it) },
                            quote.volume?.let { R.string.stock_volume to NumberFormat.getIntegerInstance().format(it) },
                        ).forEach { (id, value) ->
                            Surface(color = palette.secondaryContainer, contentColor = palette.onSecondaryContainer,
                                shape = MaterialTheme.shapes.medium) {
                                Text(stringResource(id, value), Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    Text(if (usingHistory) stringResource(R.string.stock_data_attribution)
                        else stringResource(R.string.stock_finnhub_attribution, data.asOf.orEmpty()),
                        Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelSmall,
                        color = palette.onSurfaceVariant)
                }
                val provider = (tile.details as MicroTileDetails.Stock).provider
                WidgetUpdate(tile.updated, tile.fetched, quoteSource(symbol, provider), tile.refreshStatus(),
                    provider = if (quote == null) null else if (provider == "twelve_data")
                        quote.history.lastOrNull()?.let { "Market session · " + day.format(it.date) }
                    else "Quote time · " + localStamp(quote.asOf.toEpochMilli()))
            }
            Row(Modifier.align(Alignment.End)) {
                if (quote == null) TextButton(onClick = onConfigure) { Text(stringResource(R.string.stock_configure)) }
                else if (quote.provider == "finnhub") TextButton(onClick = onConfigure) {
                    Text(stringResource(R.string.stock_chart_options))
                }
                TextButton(onClick = onClose) { Text(stringResource(R.string.micro_details_done)) }
            }
        }
    }
}
