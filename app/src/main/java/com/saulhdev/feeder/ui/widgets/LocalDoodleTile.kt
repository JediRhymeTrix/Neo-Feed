package com.saulhdev.feeder.ui.widgets

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.saulhdev.feeder.data.content.FeedPreferences
import java.time.LocalDate
import kotlin.math.roundToInt
import org.koin.compose.koinInject

internal fun localDoodleView(context: Context, showDoodle: Boolean, showLinks: Boolean): View {
    fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()
    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    fun link(text: String, url: String) = TextView(context).apply {
        this.text = text
        gravity = Gravity.CENTER
        minHeight = dp(48)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        isFocusable = true
        setOnClickListener { open(url) }
    }
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(8), dp(4), dp(8), dp(4))
        if (showDoodle) {
            val artwork = LocalSeasonalArt(context).apply {
                contentDescription = "Local daily artwork. Open Google Doodles archive."
                isFocusable = true
                setOnClickListener { open("https://doodles.google/") }
            }
            addView(artwork, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(66)))
            addView(link("Daily doodle · local artwork · Google Doodles archive", "https://doodles.google/"))
        }
        if (showLinks) {
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                val stock = link("Google Finance", "https://www.google.com/finance/")
                val sports = link("Google sports", "https://www.google.com/search?q=sports+scores")
                addView(stock, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(sports, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            })
        }
    }
}

@Composable
internal fun DailyDoodleAndLinks(modifier: Modifier = Modifier, prefs: FeedPreferences = koinInject()) {
    val doodle by prefs.showLocalDoodle.getState()
    val links by prefs.showGoogleShortcuts.getState()
    if (doodle || links) {
        androidx.compose.runtime.key(doodle, links) {
            AndroidView(factory = { localDoodleView(it, doodle, links) }, modifier = modifier)
        }
    }
}

private class LocalSeasonalArt(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val date = LocalDate.now()
    private val colors = when (date.monthValue) {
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
        repeat(14) { i ->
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
