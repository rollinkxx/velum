package com.rollinkxx.velum

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Fase 2: dijalankan setelah proses aplikasi dibunuh dan Activity dibuka ulang.
 *
 * Yang diukur: apakah sesi pulih tanpa aksi pengguna. `wasUp` adalah memo niat yang
 * seharusnya cukup untuk memulihkan otomatis; bila tidak, pengguna ditinggalkan
 * dalam keadaan "merasa terlindungi" padahal tunnel mati.
 */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VelumAuditDeathObserveTest : VelumAuditScenario("death") {

    @Test
    fun observeProcessDeathReconnect() {
        val prefs = Prefs.of(context)
        val memo = prefs.wasUp
        harness.log("death", "mulai_observasi", "wasUp" to memo, "tunnel" to VelumTunnel.state.name)

        val pulih = harness.measureUntil(90_000) { harness.tunnelUp() && harness.dnsCanary() }
        val jejakResume = harness.shell("logcat -d -s Velum:I | grep -c 'resume:'").trim()
        harness.log("death", "jejak_resume", "baris" to jejakResume)
        harness.log(
            "death",
            "selesai_observasi",
            "autoReconnectMs" to pulih,
            "tunnel" to VelumTunnel.state.name,
            "wasUp" to memo
        )

        if (pulih < 0 && VelumTunnel.state == com.wireguard.android.backend.Tunnel.State.UP) {
            fail("tunnel UP tanpa data lewat jalur (state tidak konsisten)")
        }
        assertTrue("memo niat hilang setelah proses dibunuh", memo)
        // Regresi AUD-STAB-001: niat tersimpan harus benar-benar memulihkan sesi.
        assertTrue("tidak pulih otomatis setelah proses dibunuh (wasUp=$memo)", pulih >= 0)
    }
}
