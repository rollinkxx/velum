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
import org.junit.Assume.assumeTrue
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
 * Menghubungkan WARP nyata lalu menguji: (1) airplane mode on/off, (2) degradasi
 * delay/loss via `tc netem` pada interface dasar emulator, (3) Wi-Fi off/on bila ada.
 * Butuh emulator dengan `adb root` (untuk `tc`); bila tidak tersedia, tes di-skip
 * dengan asumsi terdokumentasi, bukan dinyatakan lulus.
 */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VpnNetworkConditionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var qdiscInterface: String? = null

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
        qdiscInterface?.let { iface ->
            runCatching { shell("su -c 'tc qdisc del dev $iface root'") }
            runCatching { shell("tc qdisc del dev $iface root") }
        }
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
    fun degradedNetworkKeepsTunnelUpAndDnsWorks() {
        val iface = underlyingInterface()
        assumeTrue("Interface dasar emulator tidak ditemukan", iface != null)
        qdiscInterface = iface
        val add = shell("su -c 'tc qdisc add dev $iface root netem delay 300ms loss 5%'")
        val applied = shell("su -c 'tc qdisc show dev $iface'").contains("netem")
        assumeTrue("tc netem butuh root (adb root); output: $add", applied)

        assertTrue("Tunnel turun saat jaringan didegradasi", VelumTunnel.state == Tunnel.State.UP)
        var dnsOk = false
        repeat(3) {
            dnsOk = runCatching { sendDnsCanary(); true }.getOrDefault(false)
            if (dnsOk) return@repeat
            Thread.sleep(1_000)
        }
        assertTrue("DNS canary gagal pada jaringan terdegradasi", dnsOk)
        assertTrue("Tunnel turun setelah DNS pada jaringan terdegradasi", VelumTunnel.state == Tunnel.State.UP)
    }

    @Test
    fun wifiToggleRecoversWhenWifiAvailable() {
        val status = shell("cmd wifi status")
        assumeTrue("Wi-Fi tidak tersedia di emulator ini: $status", status.contains("Wi-Fi is enabled", true) || status.contains("Wifi is enabled", true))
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

    private fun underlyingInterface(): String? {
        val links = shell("ip -o link show up")
        val candidates = links.lineSequence()
            .mapNotNull { Regex("^\\d+:\\s+([^:@]+)").find(it)?.groupValues?.get(1) }
            .filter { it != "lo" && !it.startsWith("tun") && !it.startsWith("wg") }
            .toList()
        return candidates.firstOrNull { it.startsWith("eth") }
            ?: candidates.firstOrNull { it.startsWith("wlan") }
            ?: candidates.firstOrNull()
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
