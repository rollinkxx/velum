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
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Lapisan EMULATOR + JARINGAN NYATA (Cloudflare WARP).
 *
 * Hanya dijalankan oleh `.github/workflows/leak-emulator.yml` (filter kelas);
 * workflow instrumentasi biasa mengecualikannya lewat `notClass`, jadi tes ini
 * tidak pernah muncul sebagai PASS di run biasa. Yang diperiksa:
 * VpnService benar-benar memasang default route IPv4+IPv6 melalui interface tunnel,
 * dan lalu lintas aplikasi keluar sebagai WARP (`warp=on`/`plus`) — bukan mock.
 */
@RunWith(AndroidJUnit4::class)
class VpnRouteContractTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() {
        TestSupport.resetAppState(context)
        assumeTrue("izin VPN tidak dapat diberikan di emulator", TestSupport.grantVpnConsent(context))
    }

    @After
    fun tearDown() {
        runCatching { VelumTunnel.down(context) }
        runCatching { ReconnectMonitor.stop(context) }
        TestSupport.resetAppState(context)
    }

    @Test
    fun vpnRoutesAndRealWarpTrace() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.findViewById<Button>(R.id.toggle).performClick() }
            assertTrue(
                "tunnel tidak UP dalam 90 detik (registrasi/WARP gagal?)",
                TestSupport.waitFor(90_000) { VelumTunnel.state == Tunnel.State.UP }
            )
            // UP hanya berarti antarmuka TUN dibuat; trace baru bisa lewat setelah
            // handshake WireGuard. Tanpa ini tes bisa gagal ConnectException padahal
            // route sudah benar (terjadi di run main 48229378375).
            assertTrue(
                "handshake WireGuard tidak terjadi dalam 60 detik",
                TestSupport.waitFor(60_000) {
                    (VelumTunnel.traffic(context)?.latestHandshakeMs ?: 0L) > 0L
                }
            )

            val v4 = shell("ip route show table all")
            val v6 = shell("ip -6 route show table all")
            assertTrue(
                "tidak ada default IPv4 melalui interface tunnel:\n$v4",
                Regex("default.*dev (tun|wg)[0-9]*").containsMatchIn(v4)
            )
            assertTrue(
                "tidak ada default IPv6 melalui interface tunnel:\n$v6",
                Regex("default.*dev (tun|wg)[0-9]*").containsMatchIn(v6)
            )

            // Sengaja memakai IP literal: tes ini tidak boleh gagal karena DNS
            // emulator, dan 1.1.1.1/cdn-cgi/trace tetap membuktikan egress WARP.
            val trace = VelumFormat.parseTrace(traceText())
            assertTrue(
                "lalu lintas aplikasi tidak lewat WARP (warp=${trace.warp}, colo=${trace.colo})",
                VelumFormat.isWarpActive(trace)
            )
        }
    }

    private fun shell(command: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    private fun traceText(): String {
        var last: Exception? = null
        repeat(5) {
            try {
                val conn = URL("https://1.1.1.1/cdn-cgi/trace").openConnection() as HttpsURLConnection
                conn.connectTimeout = 15_000
                conn.readTimeout = 15_000
                conn.requestMethod = "GET"
                return conn.inputStream.bufferedReader().use { it.readText() }
            } catch (e: Exception) {
                last = e
                Thread.sleep(2_000)
            }
        }
        throw last ?: IllegalStateException("trace WARP tidak tersedia")
    }
}
