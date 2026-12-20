package com.saulhdev.feeder.ui.widgets

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.SubcomposeLayout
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koin.compose.koinInject
import com.saulhdev.feeder.data.content.FeedPreferences
import com.saulhdev.feeder.data.widgets.StockQuote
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
    grid: Boolean = false,
    onWideTiles: ((List<MicroTile>) -> Unit)? = null,
) {
    val markets by prefs.showStockTiles.getState()
    val sports by prefs.showSportsTiles.getState()
    if (!markets && !sports) return
    val sort by prefs.miniTileSort.getState()
    val layout by prefs.miniTileRows.getState()
    val provider by prefs.stockDataProvider.getState()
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
    val snapshotVersion by model.snapshotVersion.collectAsState()
    var rows by remember(markets, sports, symbols, teams, city, provider) {
        mutableStateOf(model.preview(markets, sports, symbols, teams, city, provider))
    }
    LaunchedEffect(markets, sports, symbols, teams, city, provider, snapshotVersion) {
        rows = model.load(markets, sports, symbols, teams, city, provider)
    }
    val displayRows = remember(rows, sort, layout) { microTileRows(rows, sort, layout == "separate") }
    if (onWideTiles != null) {
        SideEffect { onWideTiles(displayRows.flatten()) }
    }
    if (rows.isEmpty()) return
    val configuration = LocalConfiguration.current
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth.value.takeIf { it.isFinite() }?.roundToInt() ?: configuration.screenWidthDp
        val height = maxHeight.value.takeIf { it.isFinite() }?.roundToInt() ?: configuration.screenHeightDp
        val stockDensity = resolveWidgetDensity(stockMode, width, height, fontScale)
        val sportsDensity = resolveWidgetDensity(sportsMode, width, height, fontScale)
        Column {
            displayRows.forEach { row ->
                val cards = row.map { trackerCard(it, stockDensity, sportsDensity, width) }
                val cardWidths = cards.map { it.profile.widthDp }
                val uniformWidth = uniformTrackerWidth(cardWidths, grid, layout == "separate")
                val onTileClick: (MicroTile) -> Unit = { showMicroTileDetails(context, it, palette, frosted) }
                when {
                    grid -> {
                        val columns = trackerGridColumns(width, cardWidths)
                        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            cards.chunked(columns).forEach { line ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    line.forEach { card ->
                                        TrackerTileCard(card, Modifier.weight(1f), palette, onTileClick)
                                    }
                                    repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                    uniformWidth != null -> UniformTrackerRow(cards, uniformWidth, palette, onTileClick)
                    else -> LazyRow(
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(cards) { card ->
                            TrackerTileCard(card, Modifier.width(card.profile.widthDp.dp), palette, onTileClick)
                        }
                    }
                }
            }
        }
    }
}

private data class TrackerCard(
    val tile: MicroTile,
    val isStock: Boolean,
    val quote: StockQuote?,
    val density: WidgetDensity,
    val profile: TrackerTileProfile,
)

private fun trackerCard(
    tile: MicroTile, stockDensity: WidgetDensity, sportsDensity: WidgetDensity, width: Int,
): TrackerCard {
    val isStock = tile.details is MicroTileDetails.Stock
    val quote = (tile.details as? MicroTileDetails.Stock)?.quote
    val density = if (isStock) stockDensity else sportsDensity
    return TrackerCard(tile, isStock, quote, density, trackerTileProfile(isStock, quote != null, density, width))
}

/** Measure actual text at the uniform card width; probes use spacers instead of allocating chart Views. */
@Composable
private fun UniformTrackerRow(
    cards: List<TrackerCard>, widthDp: Int, palette: ColorScheme, onClick: (MicroTile) -> Unit,
) {
    SubcomposeLayout(Modifier.horizontalScroll(rememberScrollState())) { constraints ->
        val cardWidth = widthDp.dp.roundToPx()
        val spacing = 8.dp.roundToPx()
        val horizontalPadding = 6.dp.roundToPx()
        val verticalPadding = 4.dp.roundToPx()
        val heights = cards.mapIndexed { index, card ->
            subcompose("probe-$index") { TrackerTileBody(card, palette, renderChart = false) }
                .single().measure(Constraints.fixedWidth(cardWidth)).height
        }
        val maxHeight = heights.maxOrNull() ?: 0
        val width = (horizontalPadding * 2 + cardWidth * cards.size + spacing * (cards.size - 1).coerceAtLeast(0))
            .coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = (maxHeight + verticalPadding * 2).coerceIn(constraints.minHeight, constraints.maxHeight)
        val cardsToPlace = cards.mapIndexed { index, card ->
            subcompose("card-$index") { TrackerTileCard(card, Modifier, palette, onClick) }
                .single().measure(Constraints.fixed(cardWidth, maxHeight))
        }
        layout(width, height) {
            cardsToPlace.forEachIndexed { index, card ->
                card.placeRelative(horizontalPadding + index * (cardWidth + spacing), verticalPadding)
            }
        }
    }
}

@Composable
private fun TrackerTileCard(
    card: TrackerCard, modifier: Modifier, palette: ColorScheme, onClick: (MicroTile) -> Unit,
) {
    Surface(
        onClick = { onClick(card.tile) },
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = palette.surfaceContainerHigh,
    ) {
        TrackerTileBody(card, palette, renderChart = true)
    }
}

@Composable
private fun TrackerTileBody(card: TrackerCard, palette: ColorScheme, renderChart: Boolean) {
    val (tile, isStock, quote, density, profile) = card
    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .padding(horizontal = profile.horizontalPaddingDp.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center) {
        val secondary = palette.onSurfaceVariant
        val percent = if (isStock && tile.stock?.price != null) stockTilePercent(quote) else null
        if (percent != null) {
            val tint = movementColor(tile.stock?.direction ?: StockDirection.FLAT,
                palette.surfaceContainerHigh.toArgb(), secondary.toArgb())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(tile.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(percent, style = MaterialTheme.typography.labelSmall, color = Color(tint),
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else Text(tile.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            overflow = TextOverflow.Ellipsis, maxLines = 1)
        if (isStock) {
            val stock = tile.stock
            val price = stock?.price
            if (stock != null && price != null && quote != null) {
                val tint = movementColor(stock.direction, palette.surfaceContainerHigh.toArgb(), secondary.toArgb())
                Text(stringResource(R.string.stock_currency_price, price, quote.currency),
                    style = MaterialTheme.typography.titleLarge, fontSize = profile.priceSp.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                if (profile.chartSessions > 0 && quote.history.size >= 2) {
                    val chartSize = Modifier.fillMaxWidth().height(profile.chartHeightDp.dp)
                    if (renderChart) AndroidView(factory = ::StockHistoryChart, modifier = chartSize, update = { chart ->
                        chart.bind(quote.history.takeLast(profile.chartSessions), tint)
                    }) else Spacer(chartSize)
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
    grid: Boolean = false,
) {
    container.removeAllViews()
    container.visibility = if (tiles.isEmpty()) View.GONE else View.VISIBLE
    if (tiles.isEmpty()) return
    fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()
    for (tilesInRow in microTileRows(tiles, sort, separate)) {
        val cards = tilesInRow.map { trackerCard(it, stockDensity, sportsDensity, availableWidthDp) }
        val widths = cards.map { it.profile.widthDp }
        val uniformWidth = uniformTrackerWidth(widths, grid, separate)
        val columns = if (grid) trackerGridColumns(availableWidthDp, widths) else cards.size.coerceAtLeast(1)
        for (line in cards.chunked(columns)) {
            val row = (if (uniformWidth != null) EqualHeightTrackerRow(context) else LinearLayout(context)).apply {
                orientation = LinearLayout.HORIZONTAL
                isBaselineAligned = false
                setPadding(dp(12), dp(4), dp(12), dp(6))
            }
            line.forEachIndexed { i, card ->
                val cell = overlayTrackerCard(context, card, backgroundColor, textColor, secondaryColor) { anchor ->
                    showMicroTileDetails(dialogContext, card.tile, palette, frosted, anchor)
                }
                val cellWidth = if (grid) 0 else dp(uniformWidth ?: card.profile.widthDp)
                row.addView(cell, LinearLayout.LayoutParams(cellWidth, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (grid) weight = 1f
                    if (i < columns - 1) marginEnd = dp(8)
                })
            }
            if (grid) {
                for (i in line.size until columns) {
                    row.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f).apply {
                        if (i < columns - 1) marginEnd = dp(8)
                    })
                }
                // Direct non-scrolling children: the outer right pane owns vertical scrolling.
                container.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            } else {
                container.addView(HorizontalScrollView(context).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(row)
                })
            }
        }
    }
}

/** Preserve actual child heights and use the tallest in a single horizontal row. */
private class EqualHeightTrackerRow(context: Context) : LinearLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val tallest = (0 until childCount).maxOfOrNull { getChildAt(it).measuredHeight } ?: return
        for (i in 0 until childCount) {
            val view = getChildAt(i)
            if (view.measuredHeight != tallest) view.measure(
                MeasureSpec.makeMeasureSpec(view.measuredWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(tallest, MeasureSpec.EXACTLY),
            )
        }
    }
}

private fun overlayTrackerCard(
    context: Context, card: TrackerCard, backgroundColor: Int, textColor: Int, secondaryColor: Int, onClick: (View) -> Unit,
): LinearLayout {
    fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()
    val (tile, isStock, quote, density, profile) = card
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(48)
        setPadding(dp(profile.horizontalPaddingDp), dp(8), dp(profile.horizontalPaddingDp), dp(8))
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(backgroundColor)
            cornerRadius = dp(17).toFloat()
        }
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
        val percent = if (isStock && tile.stock?.price != null) stockTilePercent(quote) else null
        if (percent != null) {
            val tint = movementColor(tile.stock?.direction ?: StockDirection.FLAT, backgroundColor, secondaryColor)
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(context).apply {
                    text = tile.title
                    textSize = 14f
                    setTextColor(textColor)
                    setTypeface(typeface, Typeface.BOLD)
                    setSingleLine()
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(TextView(context).apply {
                    text = percent
                    textSize = 11f
                    setTextColor(tint)
                    setTypeface(typeface, Typeface.BOLD)
                    setSingleLine()
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = dp(5)
                })
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        } else label(tile.title, 14f, textColor, bold = true)
        if (isStock) {
            val stock = tile.stock
            val price = stock?.price
            if (stock != null && price != null && quote != null) {
                val tint = movementColor(stock.direction, backgroundColor, secondaryColor)
                label(context.getString(R.string.stock_currency_price, price, quote.currency),
                    profile.priceSp.toFloat(), textColor, lines = 2, top = 3)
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
                val lines = sportsTileLines(snapshot, density, context.getString(R.string.tracker_tile_nfl_source))
                label(lines.primary, 12f, secondaryColor, lines = 2)
                lines.secondary?.let { label(it, 11f, secondaryColor, lines = 2) }
            } else if (density != WidgetDensity.COMPACT) {
                label(context.getString(R.string.tracker_tile_nfl_schedule), 11f, secondaryColor, lines = 2)
            }
        }
        isFocusable = true
        setOnClickListener { anchor -> onClick(anchor) }
    }
}


@Composable
internal fun StockKeyControl(
    model: MicroTileRepository = koinInject(),
    prefs: FeedPreferences = koinInject(),
) {
    val provider by prefs.stockDataProvider.getState()
    val useTwelve = provider == "twelve_data"
    val keyTitle = if (useTwelve) R.string.stock_key_title else R.string.stock_finnhub_key_title
    var dialog by remember { mutableStateOf(false) }
    var value by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    TextButton(onClick = { value = ""; error = false; dialog = true }) { Text(stringResource(keyTitle)) }
    if (dialog) AlertDialog(
        onDismissRequest = { value = ""; dialog = false },
        title = { Text(stringResource(keyTitle)) },
        text = {
            Column {
                Text(stringResource(if (useTwelve) R.string.stock_key_description else R.string.stock_finnhub_key_description))
                OutlinedTextField(value, { value = it; error = false },
                    label = { Text("API key") }, singleLine = true,
                    isError = error, visualTransformation = PasswordVisualTransformation())
                if (error) Text("Could not save the key.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    if (model.setQuoteKey(value, provider)) { value = ""; dialog = false }
                    else error = true
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = { value = ""; dialog = false }) { Text("Cancel") } },
    )
}
