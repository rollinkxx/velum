package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * State machine yang dipakai [VelumController] untuk membedakan CONNECTING dan
 * DISCONNECTING. Pembatalan nyata operasi handshake diuji terpisah di
 * [VelumAsyncConnectionTest].
 */
class VelumControllerCancelTest {
    @Test
    fun cancelDuringConnectCancelsOperationAndLeavesBusyUntilDisconnectFinishes() {
        val machine = ConnectionUiStateMachine()
        var cancelCalls = 0

        machine.beginConnecting()
        assertTrue(machine.busy)
        assertEquals(ConnectionUiState.CONNECTING, machine.state)

        assertTrue(machine.cancelConnect {
            cancelCalls++
            assertEquals(ConnectionUiState.DISCONNECTING, machine.state)
        })
        assertEquals(1, cancelCalls)
        assertEquals(ConnectionUiState.DISCONNECTING, machine.state)
        assertTrue(machine.busy)

        // Tombol tidak boleh membatalkan operasi disconnect yang sudah berjalan.
        assertFalse(machine.cancelConnect { cancelCalls++ })
        assertEquals(1, cancelCalls)

        machine.finish()
        assertFalse(machine.busy)
        assertEquals(ConnectionUiState.IDLE, machine.state)
    }

    @Test
    fun cancelOutsideConnectingDoesNotTouchOperation() {
        val machine = ConnectionUiStateMachine()
        var cancelCalls = 0

        machine.beginDisconnecting()
        assertFalse(machine.cancelConnect { cancelCalls++ })

        assertEquals(0, cancelCalls)
        assertEquals(ConnectionUiState.DISCONNECTING, machine.state)
    }
}
