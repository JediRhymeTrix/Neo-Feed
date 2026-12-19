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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.graphics.ColorUtils
import com.saulhdev.feeder.R
import com.saulhdev.feeder.ui.theme.LocalFrostedFeed
import androidx.compose.ui.unit.dp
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
    Column {
        displayRows.forEach { row ->
            LazyRow(contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(row) { tile ->
                    Surface(
                        onClick = { showMicroTileDetails(context, tile, palette, frosted) },
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(Modifier.widthIn(min = 112.dp, max = 190.dp).padding(11.dp)) {
                            Text(tile.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                                overflow = TextOverflow.Ellipsis, maxLines = 1)
                            val stock = tile.stock
                            val secondary = MaterialTheme.colorScheme.onSurfaceVariant
                            if (stock == null) {
                                Text(tile.subtitle, style = MaterialTheme.typography.labelSmall,
                                    color = secondary, maxLines = 2)
                            } else if (stock.price != null) {
                                val quote = (tile.details as? MicroTileDetails.Stock)?.quote
                                val tint = movementColor(stock.direction, palette.surfaceContainerHigh.toArgb(), secondary.toArgb())
                                Text(if (quote != null) stringResource(R.string.stock_currency_price, stock.price, quote.currency)
                                    else stock.price, style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                                stock.move?.let {
                                    Text(it, style = MaterialTheme.typography.labelMedium, color = Color(tint),
                                        maxLines = 1, modifier = Modifier.padding(top = 2.dp))
                                }
                                if (quote != null && quote.history.size >= 2) {
                                    AndroidView(factory = ::StockHistoryChart,
                                        modifier = Modifier.fillMaxWidth().height(30.dp), update = { chart ->
                                            chart.bind(quote.history.takeLast(12), tint)
                                        })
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
) {
    container.removeAllViews()
    container.visibility = if (tiles.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
    if (tiles.isEmpty()) return
    fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()
    for (tilesInRow in microTileRows(tiles, sort, separate)) {
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(12), dp(4), dp(12), dp(6)) }
        for (tile in tilesInRow) {
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(48)
                minimumWidth = dp(107)
                setPadding(dp(12), dp(7), dp(12), dp(7))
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
                if (stock == null) {
                    label(tile.subtitle, 11f, secondaryColor, lines = 2)
                } else if (stock.price != null) {
                    val quote = (tile.details as? MicroTileDetails.Stock)?.quote
                    val tint = movementColor(stock.direction, backgroundColor, secondaryColor)
                    label(if (quote != null) context.getString(R.string.stock_currency_price, stock.price, quote.currency)
                        else stock.price, 22f, textColor, top = 3)
                    stock.move?.let { label(it, 12f, tint, top = 2, bold = true) }
                    if (quote != null && quote.history.size >= 2) {
                        addView(StockHistoryChart(context).apply {
                            bind(quote.history.takeLast(12), tint)
                        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)))
                    }
                }
                isFocusable = true
                setOnClickListener { anchor -> showMicroTileDetails(dialogContext, tile, palette, frosted, anchor) }
            }
            row.addView(cell, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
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
