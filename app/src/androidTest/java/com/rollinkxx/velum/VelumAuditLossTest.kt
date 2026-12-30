package com.rollinkxx.velum

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wireguard.android.backend.Tunnel
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Packet loss 60%, lalu blackhole total jalur UDP WARP.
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
        harness.log("loss", "diagnostik", "output" to harness.root("iptables -L OUTPUT -n -v | head -5"))
        harness.log("loss", "terpasang", "metode" to (metode ?: "TIDAK_TERSEDIA"))

        if (metode != null) {
            var sukses = 0
            repeat(SAMPEL) {
                Thread.sleep(2_500)
                if (harness.dnsCanary()) sukses++
            }
            harness.log("loss", "sampel", "sukses" to sukses, "total" to SAMPEL)
            assertTrue("tunnel turun saat packet loss 60%", VelumTunnel.state == Tunnel.State.UP)

            harness.clearLoss()
            val pulih = harness.measureUntil(60_000) { harness.dnsCanary() }
            harness.log("loss", "pulih_setelah_loss", "recoveryMs" to pulih)
            assertTrue("data tidak pulih setelah loss dilepas", pulih >= 0)
        } else {
            // Modul loss tidak tersedia: uji tautan berkedip sebagai gantinya.
            val sukses = harness.flakyLink(SIKLUS_KEDIP)
            harness.log("loss", "tautan_berkedip", "sukses" to sukses, "total" to SIKLUS_KEDIP)
            assertTrue("tunnel turun saat tautan berkedip", VelumTunnel.state == Tunnel.State.UP)
            val pulih = harness.measureUntil(60_000) { harness.dnsCanary() }
            harness.log("loss", "pulih_setelah_kedip", "recoveryMs" to pulih)
            assertTrue("data tidak pulih setelah tautan berkedip", pulih >= 0)
        }

        val terpasang = harness.blackholeWarp()
        if (!terpasang) {
            harness.log("loss", "blackhole_tidak_berpengaruh")
            return
        }
        Thread.sleep(25_000)
        harness.log("loss", "selama_blackhole", "tunnel" to VelumTunnel.state.name)
        harness.clearBlackholeWarp()
        val pulih = harness.measureUntil(300_000) { harness.dnsCanary() }
        harness.log("loss", "pulih_setelah_blackhole", "recoveryMs" to pulih)
        assertTrue("data tidak pulih setelah blackhole WARP dilepas", pulih >= 0)
    }

    private companion object {
        const val SAMPEL = 12
        const val SIKLUS_KEDIP = 6
    }
}
