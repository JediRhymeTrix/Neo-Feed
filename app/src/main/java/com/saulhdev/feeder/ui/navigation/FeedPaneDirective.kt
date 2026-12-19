package com.saulhdev.feeder.ui.navigation

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.HingePolicy
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity

/** Cover windows stay single-pane; the inner window can fit two panes at medium width. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
internal fun feedPaneDirective(): PaneScaffoldDirective {
    val info = currentWindowAdaptiveInfoV2()
    val directive = calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth(
        info, HingePolicy.AvoidSeparating,
    )
    // A horizontal tabletop fold doesn't benefit from side-by-side reading.
    return if (info.windowPosture.isTabletop || LocalDensity.current.fontScale >= 1.5f) {
        directive.copy(maxHorizontalPartitions = 1)
    } else directive
}
