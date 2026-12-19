package com.saulhdev.feeder.ui.widgets

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.graphics.ColorUtils
import com.saulhdev.feeder.R
import com.saulhdev.feeder.ui.theme.LocalFrostedFeed
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koin.compose.koinInject
import com.saulhdev.feeder.data.content.FeedPreferences
import com.saulhdev.feeder.data.weather.WeatherRepository
import com.saulhdev.feeder.data.weather.WeatherState
import kotlin.math.roundToInt

internal data class MicroTile(
    val title: String,
    val subtitle: String,
    val url: String,
    val stock: StockTilePresentation? = null,
    val details: MicroTileDetails,
)

internal fun movementColor(direction: StockDirection, backgroundColor: Int, neutralColor: Int): Int {
    val generallyLight = ColorUtils.calculateLuminance(backgroundColor) >= 0.18
    val candidate = when (direction) {
        StockDirection.UP -> if (generallyLight) 0xff006b3b.toInt() else 0xff8de4ae.toInt()
        StockDirection.DOWN -> if (generallyLight) 0xffa62d35.toInt() else 0xffffa7ad.toInt()
        StockDirection.FLAT -> neutralColor
    }
    return if (ColorUtils.calculateContrast(candidate or 0xff000000.toInt(), backgroundColor or 0xff000000.toInt()) >= 4.5) {
        candidate
    } else neutralColor
}

@Composable
internal fun MicroTileRow(
    prefs: FeedPreferences = koinInject(),
    model: MicroTileRepository = koinInject(),
    weatherRepo: WeatherRepository = koinInject(),
) {
    val markets by prefs.showStockTiles.getState()
    val sports by prefs.showSportsTiles.getState()
    if (!markets && !sports) return
    val sort by prefs.miniTileSort.getState()
    val layout by prefs.miniTileRows.getState()
    val stockMode by prefs.widgetStockDensity.getState()
    val sportsMode by prefs.widgetSportsDensity.getState()
    val symbols by prefs.widgetSymbols.getState()
    val teams by prefs.widgetTeams.getState()
    val explicitCity by prefs.weatherCity.getState()
    val weather by weatherRepo.weatherState.collectAsState()
    val city = explicitCity.ifBlank { (weather as? WeatherState.Success)?.weather?.cityName.orEmpty() }
    val context = LocalContext.current
    val palette = MaterialTheme.colorScheme
    val frosted = LocalFrostedFeed.current
    val keyVersion by model.keyVersion.collectAsState()
    var rows by remember(markets, sports, symbols, teams, city) {
        mutableStateOf(model.preview(markets, sports, symbols, teams, city))
    }
    LaunchedEffect(markets, sports, symbols, teams, city, keyVersion) {
        rows = model.load(markets, sports, symbols, teams, city)
    }
    if (rows.isEmpty()) return
    val displayRows = remember(rows, sort, layout) { microTileRows(rows, sort, layout == "separate") }
    val configuration = LocalConfiguration.current
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth.value.takeIf { it.isFinite() }?.roundToInt() ?: configuration.screenWidthDp
        val height = maxHeight.value.takeIf { it.isFinite() }?.roundToInt() ?: configuration.screenHeightDp
        val stockDensity = resolveWidgetDensity(stockMode, width, height, fontScale)
        val sportsDensity = resolveWidgetDensity(sportsMode, width, height, fontScale)
        Column {
            displayRows.forEach { row ->
                LazyRow(contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(row) { tile ->
                        val isStock = tile.details is MicroTileDetails.Stock
                        val quote = (tile.details as? MicroTileDetails.Stock)?.quote
                        val density = if (isStock) stockDensity else sportsDensity
                        val profile = trackerTileProfile(isStock, quote != null, density, width)
                        Surface(
                            onClick = { showMicroTileDetails(context, tile, palette, frosted) },
                            shape = MaterialTheme.shapes.large,
                            color = palette.surfaceContainerHigh,
                        ) {
                            Column(Modifier.width(profile.widthDp.dp).heightIn(min = 48.dp)
                                .padding(horizontal = profile.horizontalPaddingDp.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.Center) {
                                Text(tile.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                                    overflow = TextOverflow.Ellipsis, maxLines = 1)
                                val secondary = palette.onSurfaceVariant
                                if (isStock) {
                                    val stock = tile.stock
                                    val price = stock?.price
                                    if (stock != null && price != null && quote != null) {
                                        val tint = movementColor(stock.direction, palette.surfaceContainerHigh.toArgb(), secondary.toArgb())
                                        Text(stringResource(R.string.stock_currency_price, price, quote.currency),
                                            style = MaterialTheme.typography.titleLarge, fontSize = profile.priceSp.sp,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                                        stockTileMove(quote, stock.move, density)?.let {
                                            Text(it, style = MaterialTheme.typography.labelMedium, color = Color(tint),
                                                maxLines = if (density == WidgetDensity.COMPACT) 1 else 2,
                                                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                                        }
                                        if (profile.chartSessions > 0 && quote.history.size >= 2) {
                                            AndroidView(factory = ::StockHistoryChart,
                                                modifier = Modifier.fillMaxWidth().height(profile.chartHeightDp.dp), update = { chart ->
                                                    chart.bind(quote.history.takeLast(profile.chartSessions), tint)
                                                })
                                        }
                                        if (profile.showMetadata) stockTileMetadata(quote)?.let {
                                            Text(it, color = secondary, style = MaterialTheme.typography.labelSmall,
                                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                } else {
                                    val game = (tile.details as? MicroTileDetails.Sports)?.game
                                    val snapshot = remember(game) { game?.let { sportsTileSnapshot(it) } }
                                    if (snapshot != null) {
                                        val lines = sportsTileLines(snapshot, density, stringResource(R.string.tracker_tile_nfl_source))
                                        Text(lines.primary, style = MaterialTheme.typography.labelMedium, color = secondary,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        lines.secondary?.let {
                                            Text(it, style = MaterialTheme.typography.labelSmall, color = secondary, maxLines = 2,
                                                overflow = TextOverflow.Ellipsis)
                                        }
                                    } else if (density != WidgetDensity.COMPACT) {
                                        Text(stringResource(R.string.tracker_tile_nfl_schedule), style = MaterialTheme.typography.labelSmall,
                                            color = secondary, maxLines = 2)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun renderOverlayTiles(
    context: Context,
    container: LinearLayout,
    tiles: List<MicroTile>,
    backgroundColor: Int,
    palette: ColorScheme,
    textColor: Int,
    secondaryColor: Int,
    dialogContext: Context = context,
    sort: String = "recent",
    separate: Boolean = false,
    frosted: Boolean = false,
    stockDensity: WidgetDensity = WidgetDensity.BALANCED,
    sportsDensity: WidgetDensity = WidgetDensity.BALANCED,
    availableWidthDp: Int = context.resources.configuration.screenWidthDp,
) {
    container.removeAllViews()
    container.visibility = if (tiles.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
    if (tiles.isEmpty()) return
    fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()
    for (tilesInRow in microTileRows(tiles, sort, separate)) {
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(12), dp(4), dp(12), dp(6)) }
        for (tile in tilesInRow) {
            val isStock = tile.details is MicroTileDetails.Stock
            val quote = (tile.details as? MicroTileDetails.Stock)?.quote
            val density = if (isStock) stockDensity else sportsDensity
            val profile = trackerTileProfile(isStock, quote != null, density, availableWidthDp)
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(48)
                setPadding(dp(profile.horizontalPaddingDp), dp(8), dp(profile.horizontalPaddingDp), dp(8))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(backgroundColor)
                    cornerRadius = dp(17).toFloat()
                }
                val stock = tile.stock
                fun label(value: String, size: Float, color: Int, lines: Int = 1, top: Int = 0, bold: Boolean = false) {
                    addView(TextView(context).apply {
                        text = value
                        textSize = size
                        setTextColor(color)
                        maxLines = lines
                        ellipsize = TextUtils.TruncateAt.END
                        if (top > 0) setPadding(0, dp(top), 0, 0)
                        if (bold) setTypeface(typeface, Typeface.BOLD)
                    })
                }
                label(tile.title, 14f, textColor, bold = true)
                if (isStock) {
                    val price = stock?.price
                    if (stock != null && price != null && quote != null) {
                        val tint = movementColor(stock.direction, backgroundColor, secondaryColor)
                        label(context.getString(R.string.stock_currency_price, price, quote.currency),
                            profile.priceSp.toFloat(), textColor, lines = 2, top = 3)
                        stockTileMove(quote, stock.move, density)?.let {
                            label(it, 12f, tint, lines = if (density == WidgetDensity.COMPACT) 1 else 2, top = 2, bold = true)
                        }
                        if (profile.chartSessions > 0 && quote.history.size >= 2) {
                            addView(StockHistoryChart(context).apply {
                                bind(quote.history.takeLast(profile.chartSessions), tint)
                            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(profile.chartHeightDp)))
                        }
                        if (profile.showMetadata) stockTileMetadata(quote)?.let { label(it, 11f, secondaryColor, lines = 2) }
                    }
                } else {
                    val snapshot = (tile.details as? MicroTileDetails.Sports)?.game?.let { sportsTileSnapshot(it) }
                    if (snapshot != null) {
                        label(snapshot.score ?: if (density == WidgetDensity.COMPACT) snapshot.shortDate
                            else snapshot.gameTime ?: snapshot.shortDate, 12f, secondaryColor)
                        if (profile.showMetadata) {
                            val source = context.getString(R.string.tracker_tile_nfl_source)
                            label("${snapshot.shortDate} · $source", 11f, secondaryColor, lines = 2)
                        }
                    } else if (density != WidgetDensity.COMPACT) {
                        label(context.getString(R.string.tracker_tile_nfl_schedule), 11f, secondaryColor, lines = 2)
                    }
                }
                isFocusable = true
                setOnClickListener { anchor -> showMicroTileDetails(dialogContext, tile, palette, frosted, anchor) }
            }
            row.addView(cell, LinearLayout.LayoutParams(dp(profile.widthDp),
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
        }
        container.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        })
    }
}


@Composable
internal fun StockKeyControl(model: MicroTileRepository = koinInject()) {
    var dialog by remember { mutableStateOf(false) }
    var value by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    TextButton(onClick = { value = ""; error = false; dialog = true }) { Text(stringResource(R.string.stock_configure)) }
    if (dialog) AlertDialog(
        onDismissRequest = { value = ""; dialog = false },
        title = { Text(stringResource(R.string.stock_key_title)) },
        text = {
            Column {
                Text(stringResource(R.string.stock_key_description))
                OutlinedTextField(value, { value = it; error = false },
                    label = { Text("API key") }, singleLine = true,
                    isError = error, visualTransformation = PasswordVisualTransformation())
                if (error) Text("Could not save the key.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    if (model.setQuoteKey(value)) { value = ""; dialog = false }
                    else error = true
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = { value = ""; dialog = false }) { Text("Cancel") } },
    )
}
