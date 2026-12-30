package com.rollinkxx.velum

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VelumResumePolicyTest {

    private fun boleh(
        wasUp: Boolean = true,
        registered: Boolean = true,
        consentMissing: Boolean = false,
        tunnelUp: Boolean = false,
        monitorActive: Boolean = false
    ) = VelumResumePolicy.shouldResume(wasUp, registered, consentMissing, tunnelUp, monitorActive)

    @Test
    fun resumeSaatNiatTersimpanDanTunnelBelumUp() {
        assertTrue(boleh())
    }

    @Test
    fun tidakResumeTanpaNiatPengguna() {
        assertFalse(boleh(wasUp = false))
    }

    @Test
    fun tidakResumeSaatRegistrasiBelumLengkap() {
        assertFalse(boleh(registered = false))
    }

    @Test
    fun tidakResumeSaatIzinVpnDicabut() {
        assertFalse(boleh(consentMissing = true))
    }

    @Test
    fun tidakResumeSaatTunnelSudahUp() {
        assertFalse(boleh(tunnelUp = true))
    }

    @Test
    fun tidakResumeSaatMonitorMasihAktif() {
        assertFalse(boleh(monitorActive = true))
    }
}
