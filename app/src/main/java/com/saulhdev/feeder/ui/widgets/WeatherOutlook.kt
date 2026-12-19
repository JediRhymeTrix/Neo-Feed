package com.saulhdev.feeder.ui.widgets

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.weather.WeatherCode
import com.saulhdev.feeder.data.weather.WeatherData
import com.saulhdev.feeder.data.weather.apparentLabel
import com.saulhdev.feeder.data.weather.humidityLabel
import com.saulhdev.feeder.data.weather.precipLabel
import com.saulhdev.feeder.data.weather.windLabel
import com.saulhdev.feeder.ui.weather.WeatherDetail
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Both hosts give this panel their remaining space, excluding external margins. */
internal class WeatherOutlook(context: Context) : LinearLayout(context) {
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private data class Plan(
        val weather: WeatherData, val detail: WeatherDetail, val palette: ColorScheme,
        val width: Int, val budget: Int, val fontScale: Float, val locale: java.util.Locale,
        val density: Int,
    )

    private var lastPlan: Plan? = null

    fun bind(
        data: WeatherData, detail: WeatherDetail, palette: ColorScheme,
        width: Int, budget: Int, fontScale: Float, open: () -> Unit,
    ) {
        val plan = Plan(data, detail, palette, width, budget, fontScale,
            resources.configuration.locales[0], resources.displayMetrics.densityDpi)
        setOnClickListener { open() }
        if (plan == lastPlan) return
        lastPlan = plan
        removeAllViews()
        orientation = VERTICAL
        visibility = GONE
        if (width !in 1 until Int.MAX_VALUE || budget !in dp(48) until Int.MAX_VALUE) return
        val lane = width - 2 * dp(10)
        if (lane <= 0) return
        val locale = resources.configuration.locales[0]
        val dateFormat = DateTimeFormatter.ofPattern("EEE d MMM", locale)
        fun label(value: String, bold: Boolean = false) = TextView(context).apply {
            text = value
            textSize = 13f
            setTextColor((if (bold) palette.onSurface else palette.onSurfaceVariant).toArgb())
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }
        fun metric(value: WeatherRow.Metric) = when (value) {
            WeatherRow.Metric.FEELS -> context.getString(R.string.weather_feels_like, data.apparentLabel())
            WeatherRow.Metric.WIND -> context.getString(R.string.weather_outlook_wind, data.windLabel())
            WeatherRow.Metric.HUMIDITY -> context.getString(R.string.weather_humidity_pill, data.humidityLabel())
            WeatherRow.Metric.RAIN -> context.getString(R.string.weather_chance_pill, data.rainChance)
            WeatherRow.Metric.AMOUNT -> context.getString(R.string.deck_weather_precip_amount, data.precipLabel())
        }
        fun render(row: WeatherRow): View = when (row) {
            is WeatherRow.Metric -> label(metric(row))
            is WeatherRow.Day -> {
                val day = data.daily[row.index]
                val date = LocalDate.parse(day.date).format(dateFormat)
                val range = context.getString(R.string.weather_max_min,
                    "${day.high.roundToInt()}${data.unit}", "${day.low.roundToInt()}${data.unit}")
                val condition = day.code?.let { context.getString(WeatherCode.getDescriptionRes(it)) }
                label(listOfNotNull(date, condition, range).joinToString("  ·  "), true)
            }
            is WeatherRow.Hours -> LinearLayout(context).apply {
                orientation = HORIZONTAL
                for (index in row.indices) {
                    val point = data.hourly[index]
                    val cell = LinearLayout(context).apply {
                        orientation = VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                        contentDescription = context.getString(R.string.overlay_weather_hour_accessibility,
                            point.time, context.getString(WeatherCode.getDescriptionRes(point.weatherCode)),
                            "${point.temperature.roundToInt()}${data.unit}")
                        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
                        addView(label(point.time).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO })
                        addView(ImageView(context).apply {
                            setImageResource(WeatherCode.getIconRes(point.weatherCode, point.isDay))
                            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                        }, LayoutParams(dp(24), dp(24)))
                        addView(label("${point.temperature.roundToInt()}°", true).apply {
                            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                        })
                    }
                    addView(cell, LayoutParams(0, WRAP_CONTENT, 1f))
                }
            }
        }
        val views = mutableMapOf<WeatherRow, View>()
        val cell = (dp(58) * fontScale.coerceAtLeast(1f)).roundToInt()
        val rows = weatherRows(data, detail, lane, cell, budget - 2 * dp(6)) { row ->
            val view = render(row)
            views[row] = view
            view.measure(MeasureSpec.makeMeasureSpec(lane, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            view.measuredHeight + dp(4)
        }
        if (rows.isEmpty()) return
        setPadding(dp(10), dp(6), dp(10), dp(6))
        minimumHeight = dp(48)
        gravity = Gravity.CENTER_VERTICAL
        background = GradientDrawable().apply {
            setColor(palette.surfaceContainerHigh.toArgb())
            cornerRadius = dp(20).toFloat()
        }
        for (row in rows) addView(views.getValue(row), LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            bottomMargin = dp(4)
        })
        isFocusable = true
        visibility = VISIBLE
    }
}
