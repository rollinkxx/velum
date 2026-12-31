package com.rollinkxx.velum

import android.content.Context
import android.os.ParcelFileDescriptor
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
 * Skenario kondisi jaringan (eksperimental, F). Bukan gate rilis.
 *
 * Menghubungkan WARP nyata lalu menguji: (1) airplane mode on/off, (2) Wi-Fi off/on.
 * Degradasi delay/throttle diuji terpisah di [VpnDegradedNetworkTest]. Tidak ada skip:
 * kondisi yang tidak tersedia = gagal.
 *
 * Kelas ini juga mencatat satu canary DNS **baseline** pada tautan yang tidak di-shape,
 * tanpa asersi besaran. Tujuannya agar artifact run yang sama memuat RTT normal dan RTT
 * terdegradasi, sehingga kontrasnya bisa dibuktikan alih-alih diasumsikan.
 */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VpnNetworkConditionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private companion object {
        /** Tag yang sama dengan [VpnDegradedNetworkTest] agar satu filter logcat cukup. */
        const val TAG = "VelumVpnConditions"

        const val CANARY_TIMEOUT_MS = 10_000L

        /**
         * Satu paket UDP bisa hilang di tautan mana pun; baseline memakai ulangan yang sama
         * dengan canary degradasi supaya kehilangan sesaat tidak menggagalkan `setUp` dengan
         * alasan yang tidak ada hubungannya dengan skenario kondisi jaringan.
         */
        const val CANARY_ATTEMPTS = 3

        const val CANARY_RETRY_DELAY_MS = 750L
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

        VelumDnsCanary.jalankan(
            tag = TAG,
            percobaan = CANARY_ATTEMPTS,
            timeoutMs = CANARY_TIMEOUT_MS,
            jedaMs = CANARY_RETRY_DELAY_MS,
            rttMinimumMs = null,
            syaratTunnelUp = null
        )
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
    fun airplaneModeToggleRecoversTunnel() {
        val before = VelumTunnel.traffic(context)?.latestHandshakeMs ?: 0L
        shell("cmd connectivity airplane-mode enable")
        Thread.sleep(5_000)
        shell("cmd connectivity airplane-mode disable")
        val recovered = waitFor(90_000) {
            VelumTunnel.state == Tunnel.State.UP &&
                (VelumTunnel.traffic(context)?.latestHandshakeMs ?: 0L) > before
        }
        assertTrue("Tunnel tidak pulih setelah airplane mode (handshake baru tidak terlihat)", recovered)
    }

    @Test
    fun wifiToggleRecoversWhenWifiAvailable() {
        val status = shell("cmd wifi status")
        assertTrue(
            "Wi-Fi tidak tersedia di emulator ini (kondisi wajib, bukan skip): $status",
            status.contains("Wi-Fi is enabled", true) || status.contains("Wifi is enabled", true)
        )
        val before = VelumTunnel.traffic(context)?.latestHandshakeMs ?: 0L
        shell("svc wifi disable")
        Thread.sleep(5_000)
        shell("svc wifi enable")
        val recovered = waitFor(90_000) {
            VelumTunnel.state == Tunnel.State.UP &&
                (VelumTunnel.traffic(context)?.latestHandshakeMs ?: 0L) > before
        }
        assertTrue("Tunnel tidak pulih setelah Wi-Fi off/on", recovered)
    }

    private fun connect() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val sessionStartedAtMs = System.currentTimeMillis()
            scenario.onActivity { it.findViewById<Button>(R.id.action).performClick() }
            val connected = waitFor(240_000) {
                VelumTunnel.state == Tunnel.State.UP &&
                    (VelumTunnel.traffic(context)?.latestHandshakeMs ?: 0L) > sessionStartedAtMs
            }
            assertTrue("Registrasi/handshake gagal sebelum skenario kondisi jaringan", connected)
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
