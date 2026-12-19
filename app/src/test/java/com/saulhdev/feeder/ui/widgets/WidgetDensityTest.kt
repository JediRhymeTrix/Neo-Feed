package com.saulhdev.feeder.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetDensityTest {
    @Test fun autoAdaptsToCoverInnerLandscapesAndLargeText() {
        assertEquals(WidgetDensity.COMPACT, resolveWidgetDensity("auto", 384, 880, 1f))
        assertEquals(WidgetDensity.BALANCED, resolveWidgetDensity("auto", 488, 780, 1f))
        assertEquals(WidgetDensity.RICH, resolveWidgetDensity("auto", 720, 840, 1f))
        assertEquals(WidgetDensity.COMPACT, resolveWidgetDensity("auto", 840, 420, 1f))
        assertEquals(WidgetDensity.COMPACT, resolveWidgetDensity("auto", 720, 840, 1.4f))
    }

    @Test fun explicitDensityWinsAndUnknownValuesBehaveLikeAuto() {
        assertEquals(WidgetDensity.RICH, resolveWidgetDensity("rich", 384, 480, 1.5f))
        assertEquals(WidgetDensity.BALANCED, resolveWidgetDensity("balanced", 720, 840, 1f))
        assertEquals(WidgetDensity.COMPACT, resolveWidgetDensity("compact", 720, 840, 1f))
        assertEquals(WidgetDensity.BALANCED, resolveWidgetDensity("unknown", 0, 0, 1f))
    }

    @Test fun artworkGetsSmallerWithoutAddingText() {
        assertEquals(listOf(48, 66, 104), WidgetDensity.entries.map(::artworkHeightDp))
        assertEquals(listOf(5, 14, 24), WidgetDensity.entries.map(::artworkBackgroundDetails))
    }
}
