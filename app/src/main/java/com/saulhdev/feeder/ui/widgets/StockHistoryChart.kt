package com.saulhdev.feeder.ui.widgets

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import com.saulhdev.feeder.data.widgets.StockHistoryPoint
import kotlin.math.abs
import kotlin.math.roundToInt

/** Shared by the Compose card and native launcher card. No fabricated or interpolated prices. */
internal class StockHistoryChart(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trace = Path()
    private val fill = Path()
    private val margin = 4f * resources.displayMetrics.density
    private var points = emptyList<StockHistoryPoint>()
    private var lows = 0.0
    private var span = 1.0
    private var tint = 0
    private var selected: Int? = null
    private var select: ((Int) -> Unit)? = null

    fun bind(history: List<StockHistoryPoint>, color: Int, cursor: Int? = null, onSelect: ((Int) -> Unit)? = null) {
        points = history
        selected = cursor
        select = onSelect
        isClickable = onSelect != null
        tint = color
        lows = points.minOfOrNull { it.close } ?: 0.0
        val high = points.maxOfOrNull { it.close } ?: lows
        val padding = if (high == lows) maxOf(abs(lows) * .002, .01) else (high - lows) * .10
        lows -= padding
        span = high - lows + padding
        invalidate()
    }

    private fun x(index: Int) = margin + index * (width - 2 * margin) / (points.size - 1)
    private fun y(price: Double) = height - margin - (((price - lows) / span).toFloat() * (height - 2 * margin))

    override fun onDraw(canvas: Canvas) {
        if (points.size < 2 || width <= 2 * margin || height <= 2 * margin) return
        trace.reset()
        trace.moveTo(x(0), y(points.first().close))
        for (index in 1..points.lastIndex) trace.lineTo(x(index), y(points[index].close))
        fill.set(trace)
        fill.lineTo(x(points.lastIndex), height - margin)
        fill.lineTo(x(0), height - margin)
        fill.close()
        paint.color = tint
        paint.style = Paint.Style.FILL
        paint.alpha = 40
        canvas.drawPath(fill, paint)
        paint.alpha = 255
        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 2f * resources.displayMetrics.density
        canvas.drawPath(trace, paint)
        selected?.takeIf { it in points.indices }?.let { i ->
            paint.style = Paint.Style.FILL
            canvas.drawCircle(x(i), y(points[i].close), margin, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (select == null || points.size < 2 || width <= 2 * margin) return super.onTouchEvent(event)
        if (event.action == MotionEvent.ACTION_UP) {
            val fraction = ((event.x - margin) / (width - 2 * margin)).coerceIn(0f, 1f)
            select?.invoke((fraction * points.lastIndex).roundToInt())
            performClick()
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
