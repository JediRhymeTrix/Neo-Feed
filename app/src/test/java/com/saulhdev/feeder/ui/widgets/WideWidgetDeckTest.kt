package com.saulhdev.feeder.ui.widgets

import org.junit.Assert.*
import org.junit.Test

class WideWidgetDeckTest {
    @Test fun wideDeckNeedsBothWidgetsAndUsablePaneSpace() {
        assertFalse(useWideWidgetDeck(392, 1f, true, true))
        assertFalse(useWideWidgetDeck(599, 1f, true, true))
        assertTrue(useWideWidgetDeck(600, 1f, true, true))
        assertFalse(useWideWidgetDeck(820, 1f, true, false))
        assertFalse(useWideWidgetDeck(820, 1f, false, true))
    }

    @Test fun accessibilityDemandRaisesThresholdAndCanDisableSplit() {
        assertFalse(useWideWidgetDeck(700, 1.22f, true, true))
        assertTrue(useWideWidgetDeck(730, 1.22f, true, true))
        assertFalse(useWideWidgetDeck(1200, 1.45f, true, true))
    }

    @Test fun twoColumnsPlusGutterUseAvailablePaneWidth() {
        assertEquals(248, widgetDeckPartWidth(600, weather = true, wide = true))
        assertEquals(342, widgetDeckPartWidth(600, weather = false, wide = true))
        for (width in listOf(620, 720, 880, 1200)) {
            assertEquals(width, widgetDeckPartWidth(width, true, true) +
                widgetDeckPartWidth(width, false, true) + WIDGET_DECK_GAP_DP)
        }
        assertEquals(392, widgetDeckPartWidth(392, true, false))
    }
}
