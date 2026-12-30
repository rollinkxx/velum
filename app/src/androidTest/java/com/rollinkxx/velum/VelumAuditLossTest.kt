package com.rollinkxx.velum

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wireguard.android.backend.Tunnel
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Packet loss 60%, lalu blackhole total jalur UDP WARP.
 *
 * Kondisi dipasang script host (`adb shell su 0 iptables`), bukan dari proses tes:
 * `executeShellCommand` berjalan di domain SELinux aplikasi sehingga `su` ditolak.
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

        assertTrue("host tidak memasang packet loss", harness.mintaKondisi("loss"))
        var sukses = 0
        repeat(SAMPEL) {
            Thread.sleep(2_500)
            if (harness.dnsCanary()) sukses++
        }
        harness.log("loss", "sampel", "sukses" to sukses, "total" to SAMPEL)
        assertTrue("tunnel turun saat packet loss 60%", VelumTunnel.state == Tunnel.State.UP)

        assertTrue("host tidak melepas packet loss", harness.lepasKondisi("loss"))
        val pulih = harness.measureUntil(60_000) { harness.dnsCanary() }
        harness.log("loss", "pulih_setelah_loss", "recoveryMs" to pulih)
        assertTrue("data tidak pulih setelah loss dilepas", pulih >= 0)

        assertTrue("host tidak memasang blackhole", harness.mintaKondisi("blackhole"))
        Thread.sleep(25_000)
        harness.log("loss", "selama_blackhole", "tunnel" to VelumTunnel.state.name)
        assertTrue("host tidak melepas blackhole", harness.lepasKondisi("blackhole"))
        val pulih2 = harness.measureUntil(300_000) { harness.dnsCanary() }
        harness.log("loss", "pulih_setelah_blackhole", "recoveryMs" to pulih2)
        assertTrue("data tidak pulih setelah blackhole WARP dilepas", pulih2 >= 0)
    }

    private companion object {
        const val SAMPEL = 12
    }
}
