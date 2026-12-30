package com.rollinkxx.velum

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wireguard.android.backend.Tunnel
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Badai pantulan: 8 siklus Wi-Fi off/on cepat, lalu satu toggle airplane mode. */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VelumAuditFlapTest : VelumAuditScenario("flap") {

    @Test
    fun flapStormRecoversAndStaysRecoverable() {
        harness.resetState()
        sambung()
        harness.log("flap", "mulai", "siklus" to SIKLUS)

        repeat(SIKLUS) { index ->
            harness.shell("svc wifi disable")
            Thread.sleep(1_500)
            harness.shell("svc wifi enable")
            Thread.sleep(1_500)
            if (index == 0 || index == SIKLUS - 1) {
                harness.log("flap", "siklus", "ke" to index, "tunnel" to VelumTunnel.state.name)
            }
        }

        val pulih = harness.measureUntil(180_000) { harness.dnsCanary() }
        harness.log("flap", "setelah_badai", "recoveryMs" to pulih)
        assertTrue("data tidak pulih setelah $SIKLUS pantulan Wi-Fi", pulih >= 0)

        // Claim recovery tidak boleh macet: satu siklus lagi harus tetap bisa pulih.
        harness.shell("cmd connectivity airplane-mode enable")
        Thread.sleep(3_000)
        harness.shell("cmd connectivity airplane-mode disable")
        val kedua = harness.measureUntil(180_000) { harness.dnsCanary() }
        harness.log("flap", "setelah_airplane", "recoveryMs" to kedua)
        assertTrue("pemulihan kedua gagal: claim recovery kemungkinan macet", kedua >= 0)
        assertTrue("tunnel tidak UP di akhir skenario", VelumTunnel.state == Tunnel.State.UP)
    }

    private companion object {
        const val SIKLUS = 8
    }
}
