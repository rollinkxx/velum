package com.rollinkxx.velum

import android.content.Context
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wireguard.android.backend.Tunnel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Audit forensik stabilitas koneksi Velum pada emulator.
 *
 * Berbeda dari `VpnNetworkConditionTest` (airplane/Wi-Fi tunggal) dan
 * `VpnDegradedNetworkTest` (delay/throttle), kelas ini mengukur **waktu pemulihan**
 * pada kondisi yang belum tercakup: badai pantulan jaringan, packet loss, blackhole
 * endpoint, dan gangguan DNS. Semua pengukuran ditulis ke logcat sebagai JSON
 * (`VelumAudit`) lalu diringkas workflow menjadi tabel bukti.
 *
 * Prinsip: kondisi yang tidak bisa dipasang (mis. tanpa root) dicatat sebagai
 * `capability=false`, bukan dilewati diam-diam, dan invariant yang diuji tetap
 * dijalankan (tunnel tidak boleh turun, data harus pulih).
 */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VelumStabilityAuditTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val harness = VelumAuditHarness(context, "stability-audit")

    @After
    fun tearDown() {
        harness.cleanupNetworkConditions()
        runCatching { harness.shell("cmd connectivity airplane-mode disable") }
        runCatching { harness.shell("svc wifi enable") }
        runCatching { harness.shell("svc data enable") }
        runCatching { VelumTunnel.cancelIntent(Prefs.of(context)) }
        runCatching { ReconnectMonitor.stop(context) }
        runCatching { VelumTunnel.down(context) }
        harness.waitFor(20_000) { VelumTunnel.state != Tunnel.State.UP }
        runCatching { VelumApi.unregister(Prefs.of(context)) }
    }

    /** Badai pantulan: 8 siklus Wi-Fi off/on cepat, lalu satu airplane toggle. */
    @Test
    fun flapStormRecoversAndStaysRecoverable() {
        harness.resetState()
        connect("flap")
        harness.log("flap", "mulai", "siklus" to FLAP_CYCLES)

        repeat(FLAP_CYCLES) { index ->
            harness.shell("svc wifi disable")
            Thread.sleep(1_500)
            harness.shell("svc wifi enable")
            Thread.sleep(1_500)
            if (index == 0 || index == FLAP_CYCLES - 1) {
                harness.log("flap", "siklus", "ke" to index, "tunnel" to VelumTunnel.state.name)
            }
        }

        val recovery = harness.measureUntil(180_000) { harness.dnsCanary() }
        harness.log("flap", "setelah_badai", "recoveryMs" to recovery)
        assertTrue("data tidak pulih setelah $FLAP_CYCLES pantulan Wi-Fi", recovery >= 0)

        // Claim recovery tidak boleh macet: satu siklus lagi harus tetap bisa pulih.
        harness.shell("cmd connectivity airplane-mode enable")
        Thread.sleep(3_000)
        harness.shell("cmd connectivity airplane-mode disable")
        val second = harness.measureUntil(180_000) { harness.dnsCanary() }
        harness.log("flap", "setelah_airplane", "recoveryMs" to second)
        assertTrue("pemulihan kedua gagal: claim recovery kemungkinan macet", second >= 0)
    }

    /** Packet loss 60% selama 40 dtk, lalu blackhole total 25 dtk, lalu pulih. */
    @Test
    fun packetLossThenBlackholeRecovers() {
        harness.resetState()
        connect("loss")
        val mode = harness.applyLoss(60)
        harness.log("loss", "terpasang", "metode" to (mode ?: "TIDAK_TERSEDIA"))
        if (mode == null) {
            harness.log("loss", "capability_false", "catatan" to "tc dan iptables statistic tidak tersedia")
        }

        var sukses = 0
        val sampel = 12
        repeat(sampel) {
            Thread.sleep(2_500)
            if (harness.dnsCanary()) sukses++
        }
        harness.log("loss", "sampel", "sukses" to sukses, "total" to sampel)
        assertTrue("tunnel turun saat packet loss 60%", VelumTunnel.state == Tunnel.State.UP)

        if (mode != null) {
            harness.clearLoss()
            val pulih = harness.measureUntil(60_000) { harness.dnsCanary() }
            harness.log("loss", "pulih_setelah_loss", "recoveryMs" to pulih)
            assertTrue("data tidak pulih setelah loss dilepas", pulih >= 0)
        }

        // Blackhole total: meniru jalur UDP WireGuard yang diblokir.
        val host = harness.blackholeEndpoint()
        if (host == null) {
            harness.log("blackhole", "capability_false", "catatan" to "endpoint tidak terbaca/root tidak tersedia")
            return
        }
        harness.log("blackhole", "terpasang", "endpoint" to host)
        Thread.sleep(25_000)
        harness.log("blackhole", "selama_outage", "tunnel" to VelumTunnel.state.name)
        harness.clearEndpointBlackhole(host)
        val pulih = harness.measureUntil(300_000) { harness.dnsCanary() }
        harness.log("blackhole", "pulih", "recoveryMs" to pulih, "tunnel" to VelumTunnel.state.name)
        assertTrue("data tidak pulih setelah blackhole endpoint dilepas", pulih >= 0)
    }

    /** Blackhole endpoint 90 dtk: ukur deteksi dan pemulihan tanpa intervensi pengguna. */
    @Test
    fun endpointBlackholeRecoveryLatency() {
        harness.resetState()
        connect("endpoint")
        val host = harness.blackholeEndpoint()
        if (host == null) {
            harness.log("endpoint", "capability_false", "catatan" to "endpoint tidak terbaca/root tidak tersedia")
            return
        }
        harness.log("endpoint", "terpasang", "endpoint" to host)

        val gagal = harness.measureUntil(60_000) { !harness.dnsCanary() }
        harness.log("endpoint", "data_mati", "deteksiMs" to gagal, "tunnel" to VelumTunnel.state.name)

        // Tahan outage melewati ambang handshake basi (300 dtk) tidak realistis di CI;
        // 90 dtk cukup untuk melihat apakah watchdog/fallback bereaksi lebih awal.
        Thread.sleep(90_000)
        harness.log(
            "endpoint",
            "selama_outage",
            "tunnel" to VelumTunnel.state.name,
            "handshakeAgeMs" to harness.handshakeAgeMs()
        )
        harness.clearEndpointBlackhole(host)
        val pulih = harness.measureUntil(300_000) { harness.dnsCanary() }
        harness.log("endpoint", "pulih", "recoveryMs" to pulih, "tunnel" to VelumTunnel.state.name)
        assertTrue("data tidak pulih setelah blackhole endpoint dilepas", pulih >= 0)
    }

    /** DNS diblokir 30 dtk: tunnel tidak boleh ikut turun. */
    @Test
    fun dnsOutageDoesNotTearDownTunnel() {
        harness.resetState()
        connect("dns")
        if (!harness.blockDns()) {
            harness.log("dns", "capability_false", "catatan" to "iptables tidak tersedia")
            return
        }
        harness.log("dns", "terpasang")
        Thread.sleep(30_000)
        val up = VelumTunnel.state == Tunnel.State.UP
        harness.log("dns", "selama_outage", "tunnel" to VelumTunnel.state.name, "up" to up)
        harness.unblockDns()
        val pulih = harness.measureUntil(90_000) { harness.dnsCanary() }
        harness.log("dns", "pulih", "recoveryMs" to pulih)
        assertTrue("tunnel turun saat DNS diblokir 30 dtk", up)
        assertTrue("DNS tidak pulih setelah blokir dilepas", pulih >= 0)
    }

    /**
     * Fase 1 uji kematian proses: tinggalkan sesi hidup dengan memo niat tersimpan.
     * Fase 2 dijalankan workflow setelah `am force-stop` + peluncuran ulang.
     */
    @Test
    fun preparePersistentSessionForProcessDeath() {
        harness.resetState()
        connect("death")
        val prefs = Prefs.of(context)
        assertTrue("memo niat (wasUp) harus true sebelum proses dibunuh", prefs.wasUp)
        assertTrue("endpoint harus tersimpan sebelum proses dibunuh", prefs.effectiveEndpoint != null)
        harness.log("death", "siap", "wasUp" to prefs.wasUp, "endpoint" to prefs.effectiveEndpoint)
    }

    /** Fase 2: ukur apakah sesi pulih tanpa aksi pengguna setelah proses dibunuh. */
    @Test
    fun observeProcessDeathReconnect() {
        val prefs = Prefs.of(context)
        val memo = prefs.wasUp
        harness.log("death", "mulai_observasi", "wasUp" to memo, "tunnel" to VelumTunnel.state.name)
        val reconnect = harness.measureUntil(90_000) { harness.tunnelUp() && harness.dnsCanary() }
        harness.log(
            "death",
            "selesai_observasi",
            "autoReconnectMs" to reconnect,
            "tunnel" to VelumTunnel.state.name,
            "wasUp" to memo
        )
        if (reconnect < 0 && VelumTunnel.state == Tunnel.State.UP) {
            fail("tunnel UP tanpa data lewat jalur (state tidak konsisten)")
        }
        // Invariant minimum: memo niat tidak boleh hilang, agar pemulihan manual tetap mungkin.
        assertTrue("memo niat hilang setelah proses dibunuh", memo)
    }

    private fun connect(label: String) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.findViewById<Button>(R.id.action).performClick() }
            val siap = harness.measureUntil(240_000) {
                VelumTunnel.state == Tunnel.State.UP && harness.dnsCanary()
            }
            harness.log(label, "tersambung", "connectMs" to siap, "tunnel" to VelumTunnel.state.name)
            assertTrue("registrasi/handshake/data gagal sebelum skenario $label", siap >= 0)
        }
    }

    private companion object {
        const val FLAP_CYCLES = 8
    }
}
