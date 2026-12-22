package com.saulhdev.feeder.ui.weather

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.google.android.libraries.gsa.d.a.DialogListeners
import com.saulhdev.feeder.data.weather.WeatherState
import kotlinx.coroutines.Job
import com.saulhdev.feeder.manager.service.OverlayView
import com.saulhdev.feeder.ui.theme.ResolvedFeedTheme
import kotlin.math.roundToInt

/** Both feed surfaces mount the same Compose content. Only window attachment differs. */
internal object WeatherDialogHelper {
    fun showDetails(
        context: Context,
        weather: @Composable () -> WeatherState,
        colors: () -> ColorScheme,
        frosted: () -> Boolean,
        anchorView: View? = null,
        reload: (() -> Job)? = null,
        onDismiss: () -> Unit = {},
    ): ComponentDialog? = showFeedDetailsDialog(context, colors, frosted, anchorView, onDismiss) { close ->
        WeatherDetailsContent(weather(), reload, onClose = close)
    }
}

internal fun showFeedDetailsDialog(
    context: Context,
    colors: () -> ColorScheme,
    frosted: () -> Boolean,
    anchorView: View? = null,
    onDismiss: () -> Unit = {},
    content: @Composable (() -> Unit) -> Unit,
): ComponentDialog? {
    val overlay = context as? OverlayView
    val token = if (overlay != null) {
        anchorView?.windowToken ?: overlay.window.attributes.token ?: overlay.windowView?.windowToken
    } else null
    if (overlay != null && token == null) {
        onDismiss()
        return null
    }

    val dialog = ComponentDialog(context, android.R.style.Theme_Material_Dialog_NoActionBar)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    dialog.setContentView(ComposeView(dialog.context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            ResolvedFeedTheme(colors(), frosted()) {
                content(dialog::dismiss)
            }
        }
    })
    dialog.setCanceledOnTouchOutside(true)
    dialog.window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        setDimAmount(.44f)
        if (token != null) {
            val lp = attributes
            lp.token = token
            lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL
            attributes = lp
        }
    }
    val callbacks = context as? DialogListeners
    dialog.setOnShowListener { callbacks?.onShow(it) }
    dialog.setOnDismissListener {
        callbacks?.onDismiss(it)
        onDismiss()
    }
    try {
        dialog.show()
        val dm = context.resources.displayMetrics
        val config = context.resources.configuration
        val screenWidth = if (config.screenWidthDp > 0) (config.screenWidthDp * dm.density).roundToInt() else dm.widthPixels
        val width = overlay?.windowView?.width?.takeIf { it > 0 } ?: screenWidth
        val sideMargins = (32 * dm.density).roundToInt()
        val max = (480 * dm.density).roundToInt()
        dialog.window?.setLayout((width - sideMargins).coerceIn(1, max), WindowManager.LayoutParams.WRAP_CONTENT)
    } catch (_: WindowManager.BadTokenException) {
        onDismiss()
        return null
    }
    return dialog
}
