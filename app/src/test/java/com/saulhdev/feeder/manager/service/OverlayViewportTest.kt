package com.saulhdev.feeder.manager.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayViewportTest {
    @Test
    fun smallCoverAndWideInnerUseDifferentLayoutsWithoutGuessingPosture() {
        val cover = overlayViewport(300, 730, 1f)
        assertEquals(1, cover.columns)
        assertTrue(cover.stackHeader)
        val inner = overlayViewport(720, 670, 1f)
        assertEquals(2, inner.columns)
        assertFalse(inner.stackHeader)
        assertEquals(1, overlayViewport(720, 670, 1.45f).columns)
    }

    @Test
    fun shortLandscapeTakesLessVerticalSpace() {
        assertEquals(162, overlayViewport(920, 380, 1f).imageHeightDp)
    }

    @Test
    fun ordinaryEdgeCutoutDoesNotInventAHingeOrDuplicateInsets() {
        val bars = OverlayEdges(top = 32, bottom = 24)
        val notch = OverlayObstruction(300, 0, 380, 32)
        assertEquals(bars, overlaySafeEdges(680, 730, bars, listOf(notch), false))
        assertEquals(bars, overlaySafeEdges(680, 730, bars, emptyList(), false))
    }

    @Test
    fun choosesUsablePaneForAnExposedSeparatingFeature() {
        val bars = OverlayEdges(top = 32, bottom = 24)
        val vertical = OverlayObstruction(368, 0, 382, 810)
        assertEquals(OverlayEdges(top = 32, right = 382, bottom = 24),
            overlaySafeEdges(750, 810, bars, listOf(vertical), false))
        assertEquals(OverlayEdges(left = 382, top = 32, bottom = 24),
            overlaySafeEdges(750, 810, bars, listOf(vertical), true))
        val horizontal = OverlayObstruction(0, 300, 750, 320)
        assertEquals(OverlayEdges(top = 320, bottom = 24),
            overlaySafeEdges(750, 810, bars, listOf(horizontal), false))
    }
}
