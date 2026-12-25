package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ThemePaletteTest {
    @Test
    fun ofResolvesThemeAndFlags() {
        val obsidian = ThemePalette.of(ThemeTestSupport.context(AppTheme.OBSIDIAN))
        assertEquals(AppTheme.OBSIDIAN, obsidian.theme)
        assertTrue(obsidian.isObsidian)
        assertFalse(obsidian.isHardware)
        assertFalse(obsidian.isFrontDepth)
        assertFalse(obsidian.isLight)
        assertTrue(obsidian.usesGraph)
        assertFalse(obsidian.usesConsoleTelemetry)

        val hardware = ThemePalette.of(ThemeTestSupport.context(AppTheme.HARDWARE))
        assertEquals(AppTheme.HARDWARE, hardware.theme)
        assertTrue(hardware.isHardware)
        assertFalse(hardware.usesGraph)
        assertTrue(hardware.usesConsoleTelemetry)

        val frontDepth = ThemePalette.of(ThemeTestSupport.context(AppTheme.FRONT_DEPTH))
        assertEquals(AppTheme.FRONT_DEPTH, frontDepth.theme)
        assertTrue(frontDepth.isFrontDepth)
        assertTrue(frontDepth.isLight)
        assertTrue(frontDepth.usesConsoleTelemetry)
    }

    @Test
    fun buttonBackgroundCoversAllStates() {
        val palette = ThemePalette.of(ThemeTestSupport.context(AppTheme.OBSIDIAN))
        assertEquals(palette.buttonConnecting, palette.buttonBackground(ConnectionUiState.CONNECTING, false))
        assertEquals(palette.buttonDisconnecting, palette.buttonBackground(ConnectionUiState.DISCONNECTING, false))
        assertEquals(palette.buttonConnected, palette.buttonBackground(ConnectionUiState.IDLE, true))
        assertEquals(palette.buttonOff, palette.buttonBackground(ConnectionUiState.IDLE, false))
    }

    @Test
    fun statusColorCoversAllStates() {
        val palette = ThemePalette.of(ThemeTestSupport.context(AppTheme.OBSIDIAN))
        assertEquals(palette.warn, palette.statusColor(ConnectionUiState.CONNECTING, false))
        assertEquals(palette.danger, palette.statusColor(ConnectionUiState.DISCONNECTING, false))
        assertEquals(palette.signal, palette.statusColor(ConnectionUiState.IDLE, true))
        assertEquals(palette.danger, palette.statusColor(ConnectionUiState.IDLE, false))
    }

    @Test
    fun actionTextCoversAllThemes() {
        val hardware = ThemePalette.of(ThemeTestSupport.context(AppTheme.HARDWARE))
        assertEquals(
            hardware.text,
            hardware.actionText(ThemeTestSupport.context(AppTheme.HARDWARE), ConnectionUiState.IDLE, true)
        )

        val obsidian = ThemePalette.of(ThemeTestSupport.context(AppTheme.OBSIDIAN))
        val obsidianCtx = ThemeTestSupport.context(AppTheme.OBSIDIAN)
        assertTrue(obsidian.actionText(obsidianCtx, ConnectionUiState.IDLE, true) != 0)
        assertTrue(obsidian.actionText(obsidianCtx, ConnectionUiState.IDLE, false) != 0)

        val frontDepth = ThemePalette.of(ThemeTestSupport.context(AppTheme.FRONT_DEPTH))
        val frontDepthCtx = ThemeTestSupport.context(AppTheme.FRONT_DEPTH)
        assertTrue(frontDepth.actionText(frontDepthCtx, ConnectionUiState.IDLE, true) != 0)
        assertTrue(frontDepth.actionText(frontDepthCtx, ConnectionUiState.IDLE, false) != 0)
    }
}
