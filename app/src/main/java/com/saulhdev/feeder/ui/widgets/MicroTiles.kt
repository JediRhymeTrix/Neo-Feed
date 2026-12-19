package com.saulhdev.feeder.ui.widgets

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.koin.compose.koinInject
import com.saulhdev.feeder.data.content.FeedPreferences
import com.saulhdev.feeder.data.weather.WeatherRepository
import com.saulhdev.feeder.data.weather.WeatherState
import kotlin.math.roundToInt

internal data class MicroTile(val title: String, val subtitle: String, val url: String)

private fun openTile(context: Context, tile: MicroTile) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(tile.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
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
    val symbols by prefs.widgetSymbols.getState()
    val teams by prefs.widgetTeams.getState()
    val explicitCity by prefs.weatherCity.getState()
    val weather by weatherRepo.weatherState.collectAsState()
    val city = explicitCity.ifBlank { (weather as? WeatherState.Success)?.weather?.cityName.orEmpty() }
    val context = LocalContext.current
    val keyVersion by model.keyVersion.collectAsState()
    var rows by remember(markets, sports, symbols, teams, city) {
        mutableStateOf(model.preview(markets, sports, symbols, teams, city))
    }
    LaunchedEffect(markets, sports, symbols, teams, city, keyVersion) {
        rows = model.load(markets, sports, symbols, teams, city)
    }
    if (rows.isEmpty()) return
    LazyRow(contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(rows) { tile ->
            Surface(
                onClick = { openTile(context, tile) },
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(Modifier.widthIn(min = 112.dp, max = 190.dp).padding(11.dp)) {
                    Text(tile.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Text(tile.subtitle, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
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
    textColor: Int,
    secondaryColor: Int,
) {
    container.removeAllViews()
    container.visibility = if (tiles.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
    if (tiles.isEmpty()) return
    fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()
    val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(12), dp(4), dp(12), dp(6)) }
    for (tile in tiles) {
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
            addView(TextView(context).apply { setTextColor(textColor); this.text = tile.title; textSize = 14f; maxLines = 1 })
            addView(TextView(context).apply { setTextColor(secondaryColor); this.text = tile.subtitle; textSize = 11f; maxLines = 2 })
            isFocusable = true
            setOnClickListener { openTile(context, tile) }
        }
        row.addView(cell, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
    }
    container.addView(HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        addView(row)
    })
}


@Composable
internal fun StockKeyControl(model: MicroTileRepository = koinInject()) {
    var dialog by remember { mutableStateOf(false) }
    var value by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    TextButton(onClick = { value = ""; error = false; dialog = true }) { Text("Configure Finnhub quotes") }
    if (dialog) AlertDialog(
        onDismissRequest = { value = ""; dialog = false },
        title = { Text("Optional Finnhub key") },
        text = {
            Column {
                Text("Quotes use your personal Finnhub key. Leave blank and save to clear it.")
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
