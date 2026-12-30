package com.rollinkxx.velum

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Blackhole endpoint 90 dtk: ukur kapan data mati dan berapa lama pulih setelah
 * jalur dibuka kembali. Angka ini menguji batas atas deteksi yang dijanjikan
 * watchdog handshake (300 dtk basi + cooldown 120 dtk).
 */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VelumAuditEndpointTest : VelumAuditScenario("endpoint") {

    @Test
    fun endpointBlackholeRecoveryLatency() {
        harness.resetState()
        sambung()

        val host = harness.blackholeEndpoint()
        if (host == null) {
            harness.log("endpoint", "tidak_tersedia", "root" to harness.rootAvailable)
            return
        }
        harness.log("endpoint", "terpasang", "endpoint" to host)

        val mati = harness.measureUntil(60_000) { !harness.dnsCanary() }
        harness.log("endpoint", "data_mati", "deteksiMs" to mati, "tunnel" to VelumTunnel.state.name)

        Thread.sleep(90_000)
        harness.log(
            "endpoint",
            "selama_outage",
            "tunnel" to VelumTunnel.state.name,
            "handshakeAgeMs" to harness.handshakeAgeMs()
        )

        harness.clearEndpointBlackhole(host)
        val pulih = harness.measureUntil(300_000) { harness.dnsCanary() }
        harness.log("endpoint", "pulih", "recoveryMs" to pulih)
        assertTrue("data tidak pulih setelah blackhole endpoint dilepas", pulih >= 0)
    }
}
