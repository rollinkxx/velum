package com.rollinkxx.velum

import com.rollinkxx.velum.ThemeController.DashboardBlocks
import org.junit.Assert.assertEquals
import org.junit.Test

/** Kontrak blok dashboard per tema, diuji tanpa Android framework. */
class DashboardBlocksTest {

    @Test
    fun hardwareUsesConsoleAndTwoChips() {
        assertEquals(
            DashboardBlocks(
                statusIcon = true,
                graph = false,
                speeds = false,
                liveBar = false,
                ledgerMeta = false,
                console = true,
                liveWindow = true,
                arus = true
            ),
            ThemeController.dashboardBlocks(AppTheme.HARDWARE)
        )
    }

    @Test
    fun obsidianUsesGraphAndLedgerMeta() {
        assertEquals(
            DashboardBlocks(
                statusIcon = true,
                graph = true,
                speeds = true,
                liveBar = true,
                ledgerMeta = true,
                console = false,
                liveWindow = false,
                arus = false
            ),
            ThemeController.dashboardBlocks(AppTheme.OBSIDIAN)
        )
    }

    @Test
    fun frontDepthHidesOrbAndLedgerMetaButKeepsGraphAndChips() {
        assertEquals(
            DashboardBlocks(
                statusIcon = false,
                graph = true,
                speeds = true,
                liveBar = true,
                ledgerMeta = false,
                console = false,
                liveWindow = false,
                arus = true
            ),
            ThemeController.dashboardBlocks(AppTheme.FRONT_DEPTH)
        )
    }
}
