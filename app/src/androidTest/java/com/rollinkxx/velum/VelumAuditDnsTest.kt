package com.rollinkxx.velum

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wireguard.android.backend.Tunnel
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** DNS diblokir 30 dtk: tunnel tidak boleh ikut turun, DNS harus pulih setelahnya. */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VelumAuditDnsTest : VelumAuditScenario("dns") {

    @Test
    fun dnsOutageDoesNotTearDownTunnel() {
        harness.resetState()
        sambung()

        assertTrue("host tidak memasang blokir DNS", harness.mintaKondisi("dns"))
        Thread.sleep(30_000)

        val up = VelumTunnel.state == Tunnel.State.UP
        harness.log("dns", "selama_outage", "tunnel" to VelumTunnel.state.name, "up" to up)

        assertTrue("host tidak melepas blokir DNS", harness.lepasKondisi("dns"))
        val pulih = harness.measureUntil(90_000) { harness.dnsCanary() }
        harness.log("dns", "pulih", "recoveryMs" to pulih)

        assertTrue("tunnel turun saat DNS diblokir 30 dtk", up)
        assertTrue("DNS tidak pulih setelah blokir dilepas", pulih >= 0)
    }
}
