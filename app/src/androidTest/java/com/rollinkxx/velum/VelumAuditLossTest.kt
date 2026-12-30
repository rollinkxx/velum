package com.rollinkxx.velum

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wireguard.android.backend.Tunnel
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Packet loss 60% selama 30 dtk, lalu blackhole total jalur UDP endpoint 25 dtk.
 *
 * Yang diuji bukan hanya "pulih", tetapi bahwa degradasi tidak membuat aplikasi
 * menurunkan tunnel sendiri (kepanikan) dan bahwa data kembali tanpa aksi pengguna.
 */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VelumAuditLossTest : VelumAuditScenario("loss") {

    @Test
    fun packetLossThenBlackholeRecovers() {
        harness.resetState()
        sambung()

        val metode = harness.applyLoss(60)
        harness.log("loss", "terpasang", "metode" to (metode ?: "TIDAK_TERSEDIA"))

        var sukses = 0
        repeat(SAMPEL) {
            Thread.sleep(2_500)
            if (harness.dnsCanary()) sukses++
        }
        harness.log("loss", "sampel", "sukses" to sukses, "total" to SAMPEL)
        assertTrue("tunnel turun saat packet loss 60%", VelumTunnel.state == Tunnel.State.UP)

        if (metode != null) {
            harness.clearLoss()
            val pulih = harness.measureUntil(60_000) { harness.dnsCanary() }
            harness.log("loss", "pulih_setelah_loss", "recoveryMs" to pulih)
            assertTrue("data tidak pulih setelah loss dilepas", pulih >= 0)
        }

        val host = harness.blackholeEndpoint()
        if (host == null) {
            harness.log("loss", "blackhole_tidak_tersedia", "root" to harness.rootAvailable)
            return
        }
        harness.log("loss", "blackhole_terpasang", "endpoint" to host)
        Thread.sleep(25_000)
        harness.log("loss", "selama_blackhole", "tunnel" to VelumTunnel.state.name)
        harness.clearEndpointBlackhole(host)
        val pulih = harness.measureUntil(300_000) { harness.dnsCanary() }
        harness.log("loss", "pulih_setelah_blackhole", "recoveryMs" to pulih)
        assertTrue("data tidak pulih setelah blackhole endpoint dilepas", pulih >= 0)
    }

    private companion object {
        const val SAMPEL = 12
    }
}
