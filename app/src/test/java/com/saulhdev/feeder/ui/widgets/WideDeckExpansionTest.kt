package com.saulhdev.feeder.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class WideDeckExpansionTest {
    @Test fun expandsOnlyTheShorterWideColumn() {
        assertEquals(WideDeckExpansion(weatherExtraDp = 72), decideWideDeckExpansion(true, 100, 172))
        assertEquals(WideDeckExpansion(trackersExtraDp = 72), decideWideDeckExpansion(true, 172, 100))
    }

    @Test fun smallGapsAndStackedCardsNeedNoExtraContent() {
        assertEquals(WideDeckExpansion(), decideWideDeckExpansion(false, 110, 320))
        assertEquals(WideDeckExpansion(), decideWideDeckExpansion(true, 100, 139))
        assertEquals(WideDeckExpansion(), decideWideDeckExpansion(true, 139, 100))
        assertEquals(WideDeckExpansion(weatherExtraDp = 40), decideWideDeckExpansion(true, 100, 140))
    }

    @Test fun absentColumnsAndHugeGapsStayBounded() {
        assertEquals(WideDeckExpansion(), decideWideDeckExpansion(true, 0, 320))
        assertEquals(WideDeckExpansion(), decideWideDeckExpansion(true, 250, 0))
        assertEquals(WideDeckExpansion(), decideWideDeckExpansion(true, 48, Int.MAX_VALUE))
        assertEquals(WideDeckExpansion(), decideWideDeckExpansion(true, Int.MAX_VALUE, 48))
        assertEquals(WideDeckExpansion(weatherExtraDp = 420), decideWideDeckExpansion(true, 48, 1200))
        assertEquals(WideDeckExpansion(trackersExtraDp = 168), decideWideDeckExpansion(true, 1200, 48))
    }
}
