package com.saulhdev.feeder.manager.service

internal data class OverlayEdges(
    val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0,
)

internal data class OverlayObstruction(val left: Int, val top: Int, val right: Int, val bottom: Int)

internal fun overlaySafeEdges(
    width: Int,
    height: Int,
    bars: OverlayEdges,
    obstructions: List<OverlayObstruction>,
    rtl: Boolean,
): OverlayEdges {
    if (width <= 0 || height <= 0) return bars
    var safe = bars
    for (rect in obstructions) {
        val left = safe.left
        val top = safe.top
        val right = width - safe.right
        val bottom = height - safe.bottom
        if (right <= left || bottom <= top) break
        // Only split when a reported in-window occlusion actually separates usable panes.
        // Edge cutouts are already accounted for in system insets and must not count twice.
        val spansHeight = rect.top <= top && rect.bottom >= bottom
        val spansWidth = rect.left <= left && rect.right >= right
        if (spansHeight && rect.left > left && rect.right < right && rect.left <= rect.right) {
            val leftPane = rect.left - left
            val rightPane = right - rect.right
            safe = if (leftPane > rightPane || (leftPane == rightPane && !rtl)) {
                safe.copy(right = width - rect.left)
            } else safe.copy(left = rect.right)
        } else if (spansWidth && rect.top > top && rect.bottom < bottom && rect.top <= rect.bottom) {
            val topPane = rect.top - top
            val bottomPane = bottom - rect.bottom
            safe = if (topPane >= bottomPane) safe.copy(bottom = height - rect.top)
                else safe.copy(top = rect.bottom)
        }
    }
    return safe
}

internal data class OverlayViewport(val columns: Int, val stackHeader: Boolean, val imageHeightDp: Int)

internal fun overlayViewport(widthDp: Int, heightDp: Int, fontScale: Float): OverlayViewport {
    val width = widthDp.coerceAtLeast(1)
    val minColumn = (320 * fontScale.coerceIn(1f, 1.6f)).toInt()
    val columns = if (width >= minColumn * 2 + 16) 2 else 1
    val column = width / columns
    val image = (column * .56f).toInt().coerceIn(108, if (heightDp in 1..430) 162 else 240)
    val stackHeader = width < if (fontScale >= 1.3f) 392 else 320
    return OverlayViewport(columns, stackHeader, image)
}

internal data class OverlayFeedPosition(
    val articleId: String?, val index: Int, val offsetDp: Float,
)

internal data class OverlayFeedSession(
    val bookmarks: Boolean, val position: OverlayFeedPosition?, val collapsedHeader: Boolean,
    val microScrollDp: List<Float>,
)
