package com.rollinkxx.velum

import android.content.Context
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.wireguard.android.backend.Tunnel
import org.junit.After
import org.junit.Assert.assertTrue

/**
 * Kerangka satu skenario audit stabilitas.
 *
 * Satu kelas = satu kondisi. Filter instrumentasi AGP hanya menerima nama kelas
 * (`Kelas#metode` menghasilkan nol tes tanpa kegagalan), jadi pemisahan kelas adalah
 * satu-satunya cara menjalankan kondisi tertentu tanpa menjalankan seluruh suite.
 */
abstract class VelumAuditScenario(private val label: String) {
    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val harness = VelumAuditHarness(context, label)

    /** Skenario yang sengaja meninggalkan sesi hidup (uji kematian proses). */
    protected open fun pertahankanSesi(): Boolean = false

    @After
    fun bersihkan() {
        harness.cleanupNetworkConditions()
        runCatching { harness.shell("cmd connectivity airplane-mode disable") }
        runCatching { harness.shell("svc wifi enable") }
        runCatching { harness.shell("svc data enable") }
        if (pertahankanSesi()) return
        runCatching { VelumTunnel.cancelIntent(Prefs.of(context)) }
        runCatching { ReconnectMonitor.stop(context) }
        runCatching { VelumTunnel.down(context) }
        harness.waitFor(20_000) { VelumTunnel.state != Tunnel.State.UP }
        runCatching { VelumApi.unregister(Prefs.of(context)) }
    }

    /** Sambung dari UI seperti pengguna, lalu tunggu data benar-benar lewat tunnel. */
    protected fun sambung() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            var diklik = false
            scenario.onActivity {
                val tombol = it.findViewById<Button>(R.id.action)
                diklik = tombol.performClick()
                harness.log(label, "klik", "diterima" to diklik, "enabled" to tombol.isEnabled)
            }
            harness.log(label, "klik_selesai", "diterima" to diklik)
            val siap = harness.measureUntil(240_000) {
                VelumTunnel.state == Tunnel.State.UP && harness.dnsCanary()
            }
            harness.log(label, "tersambung", "connectMs" to siap, "tunnel" to VelumTunnel.state.name)
            assertTrue("registrasi/handshake/data gagal sebelum skenario $label", siap >= 0)
        }
    }
}
