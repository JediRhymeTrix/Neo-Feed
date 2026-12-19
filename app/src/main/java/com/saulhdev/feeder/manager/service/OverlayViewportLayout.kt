package com.saulhdev.feeder.manager.service

import android.content.Context
import android.content.res.Configuration
import android.util.AttributeSet
import androidx.coordinatorlayout.widget.CoordinatorLayout

/** Receives window-side configuration dispatch even when the overlay service is retained. */
class OverlayViewportLayout(context: Context, attrs: AttributeSet) : CoordinatorLayout(context, attrs) {
    var configurationChanged: ((Configuration) -> Unit)? = null

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        configurationChanged?.invoke(newConfig)
    }
}
