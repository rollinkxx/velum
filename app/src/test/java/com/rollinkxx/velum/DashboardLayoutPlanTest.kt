package com.rollinkxx.velum

import android.view.ViewGroup
import org.junit.Assert.assertEquals
import org.junit.Test

/** Perencanaan tinggi dashboard murni (tanpa View) untuk tiap tema dan viewport. */
class DashboardLayoutPlanTest {

    @Test
    fun baselineStretchesObsidianOnly() {
        val obsidian = DashboardLayoutTuner.plan(AppTheme.OBSIDIAN, 800, 1.0f, 2.0f)
        assertEquals(0, obsidian.cardHeight)
        assertEquals(1.0f, obsidian.cardWeight, 0.0f)
        assertEquals(576, obsidian.liveHeight)
        assertEquals(0, obsidian.graphHeight)
        assertEquals(1.0f, obsidian.graphWeight, 0.0f)
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, obsidian.actionHeight)
        assertEquals(0.0f, obsidian.spaceWeight, 0.0f)

        val hardware = DashboardLayoutTuner.plan(AppTheme.HARDWARE, 800, 1.0f, 2.0f)
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, hardware.cardHeight)
        assertEquals(120, hardware.graphHeight)
        assertEquals(0.0f, hardware.graphWeight, 0.0f)
        assertEquals(0, hardware.actionHeight)
        assertEquals(1.0f, hardware.actionWeight, 0.0f)

        val frontDepth = DashboardLayoutTuner.plan(AppTheme.FRONT_DEPTH, 800, 1.0f, 2.0f)
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, frontDepth.cardHeight)
        assertEquals(120, frontDepth.graphHeight)
        assertEquals(0.0f, frontDepth.graphWeight, 0.0f)
        assertEquals(0, frontDepth.actionHeight)
        assertEquals(1.0f, frontDepth.actionWeight, 0.0f)
    }

    @Test
    fun compactAndLargeFontKeepNaturalHeights() {
        for (theme in AppTheme.entries) {
            val compact = DashboardLayoutTuner.plan(theme, 640, 1.0f, 2.0f)
            assertEquals("grafik $theme", 120, compact.graphHeight)
            assertEquals("kartu $theme", ViewGroup.LayoutParams.WRAP_CONTENT, compact.cardHeight)
            assertEquals("aksi $theme", ViewGroup.LayoutParams.WRAP_CONTENT, compact.actionHeight)
            assertEquals("spacer $theme", 1.0f, compact.spaceWeight, 0.0f)

            val largeFont = DashboardLayoutTuner.plan(theme, 800, 1.3f, 1.0f)
            assertEquals("font $theme", ViewGroup.LayoutParams.WRAP_CONTENT, largeFont.cardHeight)
            assertEquals("font spacer $theme", 1.0f, largeFont.spaceWeight, 0.0f)
        }
    }
}
