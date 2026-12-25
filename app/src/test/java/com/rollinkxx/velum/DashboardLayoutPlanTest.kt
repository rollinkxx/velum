package com.rollinkxx.velum

import android.view.ViewGroup
import org.junit.Assert.assertEquals
import org.junit.Test

/** Perencanaan tinggi dashboard murni (tanpa View) untuk tiap tema dan viewport. */
class DashboardLayoutPlanTest {

    @Test
    fun baselineFillsCardsAndKeepsActionCompact() {
        for (theme in AppTheme.entries) {
            val plan = DashboardLayoutTuner.plan(theme, 800, 1.0f, 2.0f)
            assertEquals("kartu $theme", 0, plan.cardHeight)
            assertEquals("bobot kartu $theme", 1.0f, plan.cardWeight, 0.0f)
            assertEquals("live $theme", 0, plan.liveHeight)
            assertEquals("bobot live $theme", 1.0f, plan.liveWeight, 0.0f)
            assertEquals("aksi $theme", ViewGroup.LayoutParams.WRAP_CONTENT, plan.actionHeight)
            assertEquals("bobot aksi $theme", 0.0f, plan.actionWeight, 0.0f)
            assertEquals("spacer $theme", 0.0f, plan.spaceWeight, 0.0f)
        }

        val obsidian = DashboardLayoutTuner.plan(AppTheme.OBSIDIAN, 800, 1.0f, 2.0f)
        assertEquals(0, obsidian.graphHeight)
        assertEquals(1.0f, obsidian.graphWeight, 0.0f)
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, obsidian.consoleHeight)

        val frontDepth = DashboardLayoutTuner.plan(AppTheme.FRONT_DEPTH, 800, 1.0f, 2.0f)
        assertEquals(0, frontDepth.graphHeight)
        assertEquals(1.0f, frontDepth.graphWeight, 0.0f)
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, frontDepth.consoleHeight)

        val hardware = DashboardLayoutTuner.plan(AppTheme.HARDWARE, 800, 1.0f, 2.0f)
        assertEquals(120, hardware.graphHeight)
        assertEquals(0.0f, hardware.graphWeight, 0.0f)
        assertEquals(0, hardware.consoleHeight)
        assertEquals(1.0f, hardware.consoleWeight, 0.0f)
    }

    @Test
    fun compactAndLargeFontKeepNaturalHeights() {
        for (theme in AppTheme.entries) {
            val compact = DashboardLayoutTuner.plan(theme, 640, 1.0f, 2.0f)
            assertEquals("grafik $theme", 120, compact.graphHeight)
            assertEquals("bobot grafik $theme", 0.0f, compact.graphWeight, 0.0f)
            assertEquals("kartu $theme", ViewGroup.LayoutParams.WRAP_CONTENT, compact.cardHeight)
            assertEquals("live $theme", ViewGroup.LayoutParams.WRAP_CONTENT, compact.liveHeight)
            assertEquals("aksi $theme", ViewGroup.LayoutParams.WRAP_CONTENT, compact.actionHeight)
            assertEquals("bobot aksi $theme", 0.0f, compact.actionWeight, 0.0f)
            assertEquals("spacer $theme", 0.0f, compact.spaceWeight, 0.0f)
            assertEquals("console $theme", ViewGroup.LayoutParams.WRAP_CONTENT, compact.consoleHeight)
            assertEquals("bobot console $theme", 0.0f, compact.consoleWeight, 0.0f)

            val largeFont = DashboardLayoutTuner.plan(theme, 800, 1.3f, 1.0f)
            assertEquals("font $theme", ViewGroup.LayoutParams.WRAP_CONTENT, largeFont.cardHeight)
            assertEquals("font aksi $theme", ViewGroup.LayoutParams.WRAP_CONTENT, largeFont.actionHeight)
            assertEquals("font spacer $theme", 0.0f, largeFont.spaceWeight, 0.0f)
        }
    }
}
