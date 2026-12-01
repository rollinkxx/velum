package com.rollinkxx.velum

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VelumIntentStateTest {
    @Test
    fun bumpIntentMenandaiGenerasiLamaBasiDanMenyimpanArah() {
        val first = VelumTunnel.bumpIntent(true)
        assertTrue(VelumTunnel.desiredUp)
        assertFalse(VelumTunnel.intentStale(first))

        val second = VelumTunnel.bumpIntent(false)
        assertFalse(VelumTunnel.desiredUp)
        assertTrue(VelumTunnel.intentStale(first))
        assertFalse(VelumTunnel.intentStale(second))
    }

    @Test
    fun cancelIntentMelaporkanKegagalanCommit() {
        val result = VelumTunnel.cancelIntent { false }
        assertFalse(result.persisted)
        assertFalse(VelumTunnel.desiredUp)
    }

    @Test
    fun cancelIntentMelaporkanKeberhasilanCommit() {
        val result = VelumTunnel.cancelIntent { true }
        assertTrue(result.persisted)
        assertFalse(VelumTunnel.desiredUp)
    }

    @Test
    fun syncDesiredUpTidakMenaikkanGenerasi() {
        val gen = VelumTunnel.bumpIntent(true)
        VelumTunnel.syncDesiredUp(false)
        assertFalse(VelumTunnel.desiredUp)
        assertFalse(VelumTunnel.intentStale(gen))
    }
}
