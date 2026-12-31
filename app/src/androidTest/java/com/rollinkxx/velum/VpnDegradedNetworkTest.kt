package com.rollinkxx.velum

import android.content.Context
import android.os.ParcelFileDescriptor
import android.util.Log
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wireguard.android.backend.Tunnel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Degradasi jaringan (gate rilis `VPN network conditions`).
 *
 * Delay/throttle dipasang dari host sebelum kelas ini dijalankan. Bentuknya harus
 * shaping yang terbukti terpasang: `adb emu network delay/speed` hanya menjawab `OK`
 * di console tanpa jaminan berlaku, sehingga gate pernah menguji tautan normal dua kali.
 * Kelas ini memverifikasi tunnel tetap UP dan DNS tetap berjalan **pada tautan yang
 * benar-benar lambat**.
 *
 * RTT canary dituntut minimal [MIN_DEGRADED_RTT_MS]: pada tautan normal RTT ~20 ms,
 * sehingga nilai di bawah ambang berarti shaping tidak terpasang dan skenario degradasi
 * tidak pernah diuji. Asersi ini membuat gate gagal, bukan hijau palsu.
 *
 * Canary DNS memakai ulangan terbatas: satu paket UDP bisa hilang di jalur lambat,
 * dan itu bukan kegagalan perilaku produk. Kegagalan yang bertahan setelah semua
 * percobaan habis, atau tunnel yang turun di tengah jalan, tetap menggagalkan tes.
 */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VpnDegradedNetworkTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private companion object {
        const val TAG = "VelumVpnConditions"

        /** Batas percobaan canary; kegagalan akhir tetap menggagalkan tes. */
        const val CANARY_ATTEMPTS = 3

        /** Batas tunggu per percobaan (cukup untuk RTT 300 ms + antrean throttle). */
        const val CANARY_TIMEOUT_MS = 10_000L

        /** Jeda pendek antarpercobaan agar retransmisi DNS sempat terjadi. */
        const val CANARY_RETRY_DELAY_MS = 750L

        /**
         * Ambang RTT minimum pada tautan terdegradasi.
         *
         * `tc netem` memasang delay pada **egress** satu interface, jadi satu sampel delay
         * (300±50 ms) menambah RTT sekali, bukan dua kali. Perkiraan RTT terdegradasi:
         * 10..17 ms baseline + 250..350 ms delay + ~30 ms serialisasi throttle 50 kbps
         * = ~290..400 ms. Ambang 200 ms duduk di tengah celah itu: ~10x di atas baseline
         * terukur (10..17 ms) sehingga tautan normal tidak mungkin lolos, dan ~90 ms di
         * bawah lantai terdegradasi sehingga jitter -50 ms tidak membuat gate merah palsu.
         */
        const val MIN_DEGRADED_RTT_MS = 200L
    }

    @Before
    fun setUp() {
        val prefs = Prefs.of(context)
        runCatching { VelumTunnel.cancelIntent(prefs) }
        runCatching { ReconnectMonitor.stop(context) }
        runCatching { VelumTunnel.down(context) }
        waitFor(20_000) { VelumTunnel.state != Tunnel.State.UP }
        runCatching { VelumApi.unregister(prefs) }
        prefs.clear()
        prefs.wasUp = false

        val pkg = context.packageName
        shell("appops set $pkg ACTIVATE_VPN allow")
        connect()
    }

    @After
    fun tearDown() {
        val prefs = runCatching { Prefs.of(context) }.getOrNull() ?: return
        runCatching { VelumTunnel.cancelIntent(prefs) }
        runCatching { ReconnectMonitor.stop(context) }
        runCatching { VelumTunnel.down(context) }
        waitFor(20_000) { VelumTunnel.state != Tunnel.State.UP }
        runCatching { VelumApi.unregister(prefs) }
    }

    @Test
    fun degradedNetworkKeepsTunnelUpAndDnsWorks() {
        val degraded = InstrumentationRegistry.getArguments().getString("velumDegraded")
        assertTrue("argumen velumDegraded wajib true", "true" == degraded)

        assertTrue("Tunnel tidak UP saat jaringan didegradasi", VelumTunnel.state == Tunnel.State.UP)
        repeat(3) { attempt ->
            VelumDnsCanary.jalankan(
                tag = TAG,
                percobaan = CANARY_ATTEMPTS,
                timeoutMs = CANARY_TIMEOUT_MS,
                jedaMs = CANARY_RETRY_DELAY_MS,
                rttMinimumMs = MIN_DEGRADED_RTT_MS,
                syaratTunnelUp = { VelumTunnel.state == Tunnel.State.UP }
            )
            Log.i(TAG, "DNS canary degradasi #${attempt + 1} sukses")
        }
        assertTrue("Tunnel turun setelah DNS pada jaringan terdegradasi", VelumTunnel.state == Tunnel.State.UP)
    }

    private fun connect() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val sessionStartedAtMs = System.currentTimeMillis()
            scenario.onActivity { it.findViewById<Button>(R.id.action).performClick() }
            val connected = waitFor(240_000) {
                VelumTunnel.state == Tunnel.State.UP &&
                    (VelumTunnel.traffic(context)?.latestHandshakeMs ?: 0L) > sessionStartedAtMs
            }
            assertTrue("Registrasi/handshake gagal sebelum skenario degradasi", connected)
        }
    }

    private fun shell(command: String): String {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use { it.readText() }
    }

    private fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(250)
        }
        return condition()
    }
}
