package com.rollinkxx.velum

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VelumIntentPolicyTest {
    @Test
    fun operasiTidakBasiSelaluBolehMembersihkan() {
        assertTrue(VelumIntentPolicy.shouldDownAfterFailedConnect(intentStale = false, desiredUp = true))
        assertTrue(VelumIntentPolicy.shouldDownAfterFailedConnect(intentStale = false, desiredUp = false))
    }

    @Test
    fun operasiBasiTidakMematikanTunnelSaatNiatBaruSambung() {
        assertFalse(VelumIntentPolicy.shouldDownAfterFailedConnect(intentStale = true, desiredUp = true))
    }

    @Test
    fun operasiBasiMematikanTunnelSaatNiatBaruPutus() {
        assertTrue(VelumIntentPolicy.shouldDownAfterFailedConnect(intentStale = true, desiredUp = false))
    }

    @Test
    fun unregisterHanyaSaatGenerasiMasihTerbaru() {
        assertTrue(VelumIntentPolicy.shouldUnregister(intentStale = false))
        assertFalse(VelumIntentPolicy.shouldUnregister(intentStale = true))
    }

    @Test
    fun kegagalanCommitHarusDilaporkan() {
        assertTrue(VelumIntentPolicy.shouldReportCancelFailure(persisted = false))
        assertFalse(VelumIntentPolicy.shouldReportCancelFailure(persisted = true))
    }
}
