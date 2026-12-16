package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Test

class VelumConnectionAppearanceTest {
    @Test
    fun disconnectedUsesNeutralButtonAndStatus() {
        assertEquals(R.drawable.bg_power_button_off,
            VelumConnectionAppearance.buttonBackground(ConnectionUiState.IDLE, false))
        assertEquals(R.color.danger, VelumConnectionAppearance.statusColor(ConnectionUiState.IDLE, false))
    }

    @Test
    fun connectingUsesAmberButtonAndStatus() {
        assertEquals(R.drawable.bg_power_button_connecting,
            VelumConnectionAppearance.buttonBackground(ConnectionUiState.CONNECTING, false))
        assertEquals(R.color.warning, VelumConnectionAppearance.statusColor(ConnectionUiState.CONNECTING, false))
    }

    @Test
    fun connectedUsesGreenButtonAndStatus() {
        assertEquals(R.drawable.bg_power_button_connected,
            VelumConnectionAppearance.buttonBackground(ConnectionUiState.IDLE, true))
        assertEquals(R.color.ok, VelumConnectionAppearance.statusColor(ConnectionUiState.IDLE, true))
    }

    @Test
    fun disconnectingUsesRedButtonAndStatus() {
        assertEquals(R.drawable.bg_power_button_disconnecting,
            VelumConnectionAppearance.buttonBackground(ConnectionUiState.DISCONNECTING, true))
        assertEquals(R.color.danger, VelumConnectionAppearance.statusColor(ConnectionUiState.DISCONNECTING, true))
    }
}
