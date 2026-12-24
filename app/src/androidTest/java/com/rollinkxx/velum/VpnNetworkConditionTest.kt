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
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.UUID

/**
 * Skenario kondisi jaringan (eksperimental, F). Bukan gate rilis.
 *
 * Menghubungkan WARP nyata lalu menguji: (1) airplane mode on/off, (2) Wi-Fi off/on.
 * Degradasi delay/throttle diuji terpisah di [VpnDegradedNetworkTest] lewat emulator
 * console (host side, tanpa root). Tidak ada skip: kondisi yang tidak tersedia = gagal.
 */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VpnNetworkConditionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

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

    private fun sendDnsCanary() {
        val name = "velum-" + UUID.randomUUID().toString().replace("-", "") + ".invalid"
        val id = java.security.SecureRandom().nextInt(0x10000)
        val query = ByteArrayOutputStream().apply {
            java.io.DataOutputStream(this).use { out ->
                out.writeShort(id)
                out.writeShort(0x0100)
                out.writeShort(1)
                out.writeShort(0)
                out.writeShort(0)
                out.writeShort(0)
                name.split('.').forEach { label ->
                    val bytes = label.toByteArray(Charsets.US_ASCII)
                    out.writeByte(bytes.size)
                    out.write(bytes)
                }
                out.writeByte(0)
                out.writeShort(1)
                out.writeShort(1)
            }
        }.toByteArray()
        Log.i("VelumVpnConditions", "DNS_CANARY=" + name)
        DatagramSocket().use { socket ->
            socket.soTimeout = 10_000
            val resolver = InetAddress.getByName("1.1.1.1")
            socket.send(DatagramPacket(query, query.size, resolver, 53))
            val data = ByteArray(2048)
            val packet = DatagramPacket(data, data.size)
            socket.receive(packet)
            assertTrue("Respons DNS canary terlalu pendek", packet.length >= 12)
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
