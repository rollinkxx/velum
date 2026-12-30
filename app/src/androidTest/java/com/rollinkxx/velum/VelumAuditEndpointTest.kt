package com.rollinkxx.velum

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Blackhole seluruh ingress WARP selama 90 dtk: ukur kapan data mati dan berapa lama
 * pulih setelah jalur dibuka. Angka ini menguji batas atas deteksi yang dijanjikan
 * watchdog handshake (300 dtk basi + cooldown 120 dtk) tanpa harus menunggu 7 menit.
 */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VelumAuditEndpointTest : VelumAuditScenario("endpoint") {

    @Test
    fun endpointBlackholeRecoveryLatency() {
        harness.resetState()
        sambung()

        val terpasang = harness.blackholeWarp()
        harness.log("endpoint", "blackhole", "terpasang" to terpasang)
        if (!terpasang) {
            harness.log("endpoint", "tidak_berpengaruh", "root" to harness.rootAvailable)
            return
        }

        Thread.sleep(90_000)
        harness.log(
            "endpoint",
            "selama_outage",
            "tunnel" to VelumTunnel.state.name,
            "handshakeAgeMs" to harness.handshakeAgeMs()
        )

        harness.clearBlackholeWarp()
        val pulih = harness.measureUntil(300_000) { harness.dnsCanary() }
        harness.log("endpoint", "pulih", "recoveryMs" to pulih)
        assertTrue("data tidak pulih setelah blackhole WARP dilepas", pulih >= 0)
    }
}
