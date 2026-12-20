package com.saulhdev.feeder.ui.widgets

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.view.ContextThemeWrapper
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.saulhdev.feeder.R
import com.saulhdev.feeder.data.content.FeedPreferences
import java.time.ZonedDateTime
import kotlin.math.roundToInt
import org.koin.compose.koinInject

internal fun localDoodleView(
    context: Context,
    expanded: Boolean = false,
    density: WidgetDensity = WidgetDensity.BALANCED,
    now: () -> ZonedDateTime = { ZonedDateTime.now() },
): View {
    fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()
    return FrameLayout(context).apply {
        setPadding(dp(8), dp(4), dp(8), dp(4))
        val artwork = LocalSeasonalArt(context, if (expanded) WidgetDensity.RICH else density, now).apply {
            contentDescription = context.getString(R.string.daily_artwork_description)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        val artHeight = if (expanded) {
            (context.resources.configuration.screenHeightDp * .40f).roundToInt().coerceIn(120, 360)
        } else artworkHeightDp(density)
        addView(artwork, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(artHeight)))
        if (!expanded) artwork.setOnClickListener { anchor ->
            val themed = ContextThemeWrapper(context, R.style.AppTheme)
            val largerArt = localDoodleView(themed, expanded = true, now = now)
            val dialog = MaterialAlertDialogBuilder(themed).setView(largerArt).create()
            largerArt.setOnClickListener { dialog.dismiss() }
            showWidgetDialog(context, anchor, dialog)
        }
    }
}

@Composable
internal fun DailyDoodle(modifier: Modifier = Modifier, prefs: FeedPreferences = koinInject()) {
    val doodle by prefs.showLocalDoodle.getState()
    if (!doodle) return
    val mode by prefs.widgetDoodleDensity.getState()
    val refresh = koinInject<FeedRefresh>()
    val today by refresh.today.collectAsState()
    val configuration = LocalConfiguration.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widthDp = if (constraints.hasBoundedWidth) maxWidth.value.roundToInt() else configuration.screenWidthDp
        val density = resolveWidgetDensity(mode, widthDp, configuration.screenHeightDp, configuration.fontScale)
        key(density, today) { AndroidView(factory = { localDoodleView(it, density = density, now = refresh.now) }, modifier = Modifier.fillMaxWidth()) }
    }
}

private class LocalSeasonalArt(
    context: Context, private val density: WidgetDensity, private val clock: () -> ZonedDateTime,
) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var date = clock().toLocalDate()
    private var colors = palette()
    private val rollover = object : Runnable {
        override fun run() {
            val now = clock()
            date = now.toLocalDate()
            colors = palette()
            invalidate()
            val tomorrow = date.plusDays(1).atStartOfDay(now.zone)
            postDelayed(this, java.time.Duration.between(now, tomorrow).toMillis().coerceAtLeast(1000L))
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        rollover.run()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(rollover)
        super.onDetachedFromWindow()
    }

    private fun palette() = when (date.monthValue) {
        in 3..5 -> intArrayOf(0xff294439.toInt(), 0xffb0e487.toInt(), 0xffffacd5.toInt())
        in 6..8 -> intArrayOf(0xff174857.toInt(), 0xff85e2de.toInt(), 0xffffcb79.toInt())
        in 9..11 -> intArrayOf(0xff643a2a.toInt(), 0xffffb17a.toInt(), 0xffffe18c.toInt())
        else -> intArrayOf(0xff27365f.toInt(), 0xffacceff.toInt(), 0xffeddefb.toInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val h = height.toFloat(); val w = width.toFloat()
        p.color = colors[0]
        canvas.drawRoundRect(0f, 0f, w, h, h / 3f, h / 3f, p)
        p.color = colors[1]
        repeat(artworkBackgroundDetails(density)) { i ->
            val x = w * ((date.dayOfYear * (7 + i) + i * 13) % 100) / 100f
            val y = h * (10 + ((date.dayOfYear * (3 + i) + i * 7) % 79)) / 100f
            if (x < w * .41f || x > w * .59f) canvas.drawCircle(x, y, h * (.018f + (i % 2) * .01f), p)
        }
        val save = canvas.save()
        canvas.translate(w / 2, h / 2)
        canvas.rotate((date.dayOfYear * 13 % 360).toFloat())
        val petals = 5 + date.dayOfYear % 4
        repeat(petals) {
            p.color = colors[1 + it % 2]
            canvas.drawOval(-h * .075f, -h * .39f, h * .075f, -h * .1f, p)
            canvas.rotate(360f / petals)
        }
        p.color = Color.WHITE
        canvas.drawCircle(0f, 0f, h * .065f, p)
        canvas.restoreToCount(save)
    }
}
