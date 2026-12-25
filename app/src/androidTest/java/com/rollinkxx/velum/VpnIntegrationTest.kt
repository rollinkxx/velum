package com.rollinkxx.velum

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.ParcelFileDescriptor
import android.util.Log
import android.widget.Button
import androidx.lifecycle.Lifecycle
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
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Uji integrasi black-box menggunakan layanan Cloudflare WARP nyata.
 * Registrasi, handshake baru, route dual-stack, DNS, dan egress WARP diverifikasi
 * dari emulator GitHub Actions; tidak ada mock jaringan pada tes ini.
 */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VpnIntegrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() {
        val prefs = Prefs.of(context)
        runCatching { VelumTunnel.cancelIntent(prefs) }
        runCatching { ReconnectMonitor.stop(context) }
        runCatching { VelumTunnel.down(context) }
        waitFor(20_000) { VelumTunnel.state != Tunnel.State.UP }
        // Coba hapus registrasi tes yang mungkin tertinggal dari proses emulator
        // sebelumnya sebelum membuat identitas baru.
        runCatching { VelumApi.unregister(prefs) }
        prefs.clear()
        prefs.wasUp = false

        val pkg = context.packageName
        shell("appops set $pkg ACTIVATE_VPN allow")
        val appOp = shell("appops get $pkg ACTIVATE_VPN")
        assertTrue("ACTIVATE_VPN tidak diizinkan: $appOp", appOp.contains("allow", true))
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
    fun realRegistrationHandshakeDualStackAndWarpEgress() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val sessionStartedAtMs = System.currentTimeMillis()
            scenario.onActivity { it.findViewById<Button>(R.id.action).performClick() }

            val prefs = Prefs.of(context)
            val connected = waitFor(240_000) {
                VelumTunnel.state == Tunnel.State.UP &&
                    (VelumTunnel.traffic(context)?.latestHandshakeMs ?: 0L) > sessionStartedAtMs
            }
            assertTrue(
                "Registrasi/handshake gagal; endpoint=" + prefs.effectiveEndpoint +
                    " state=" + VelumTunnel.state,
                connected
            )
            assertTrue("Registrasi WARP tidak tersimpan", prefs.isRegistered)

            val endpoint = prefs.effectiveEndpoint
                ?: throw AssertionError("Endpoint efektif kosong setelah handshake")
            assertTrue(
                "Endpoint bukan host ingress yang diizinkan: " + endpoint,
                VelumProbePolicy.isWarpIngressHost(VelumFormat.hostPart(endpoint))
            )

            val routes4 = shell("ip route show table all")
            val routes6 = shell("ip -6 route show table all")
            assertTrue(
                "Default route IPv4 tidak melalui VPN:\n" + routes4,
                Regex("default.*dev (tun|wg)[0-9]*").containsMatchIn(routes4)
            )
            assertTrue(
                "Default route IPv6 tidak melalui VPN:\n" + routes6,
                Regex("default.*dev (tun|wg)[0-9]*").containsMatchIn(routes6)
            )

            val cm = context.getSystemService(ConnectivityManager::class.java)
            val active = cm.activeNetwork ?: throw AssertionError("active network kosong")
            val caps = cm.getNetworkCapabilities(active)
                ?: throw AssertionError("NetworkCapabilities kosong")
            assertTrue("Active network bukan VPN", caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
            val dns = cm.getLinkProperties(active)?.dnsServers
                ?.mapNotNull { it.hostAddress?.substringBefore("%") }?.toSet().orEmpty()
            assertTrue("DNS VPN tidak sesuai: " + dns, dns.containsAll(setOf("1.1.1.1", "1.0.0.1")))

            val trace4 = VelumApi.fetchTrace()
            assertTrue(
                "Egress IPv4 bukan WARP: " + trace4.warp + "/" + trace4.colo,
                VelumTrace.isWarpActive(trace4)
            )
            val trace6 = VelumTrace.parseTrace(traceOverIpv6(resolveIpv6()))
            assertTrue(
                "Egress IPv6 bukan WARP: " + trace6.warp + "/" + trace6.colo,
                VelumTrace.isWarpActive(trace6)
            )
            val beforeCanary = VelumTunnel.traffic(context)
                ?: throw AssertionError("Statistik tunnel tidak tersedia sebelum DNS canary")
            sendDnsCanary()
            assertTrue(
                "DNS canary tidak meningkatkan TX WireGuard",
                waitFor(5_000) {
                    (VelumTunnel.traffic(context)?.txBytes ?: 0L) > beforeCanary.txBytes
                }
            )
            assertTrue(
                "DNS canary tidak meningkatkan RX WireGuard",
                waitFor(5_000) {
                    (VelumTunnel.traffic(context)?.rxBytes ?: 0L) > beforeCanary.rxBytes
                }
            )

            // Validasi sumber data yang dipakai dashboard: byte peer dari GoBackend
            // harus tersedia dan bertambah setelah request nyata melewati tunnel.
            val dashboardReady = waitFor(10_000) {
                val snapshot = VelumTrafficSession.snapshot()
                snapshot.active && snapshot.available
            }
            assertTrue("Dashboard tidak dapat membaca statistik peer WireGuard", dashboardReady)
            val dashboardBefore = VelumTrafficSession.snapshot().reading
            VelumApi.fetchTrace()
            assertTrue(
                "Total trafik dashboard tidak bertambah setelah request melalui VPN",
                waitFor(10_000) {
                    val current = VelumTrafficSession.snapshot().reading
                    current.rxTotalBytes > dashboardBefore.rxTotalBytes &&
                        current.txTotalBytes > dashboardBefore.txTotalBytes
                }
            )

            // Pastikan handshake dan tunnel masih hidup setelah trace dan DNS, bukan
            // hanya sempat UP sesaat ketika dialog izin VPN selesai.
            assertTunnelStable("setelah trace dan DNS canary", sessionStartedAtMs)

            // Simulasikan idle melewati satu interval PersistentKeepalive WireGuard (25 detik).
            // Setelah idle, tunnel harus tetap UP dan harus mampu mengalirkan trafik lagi.
            Thread.sleep(35_000)
            assertTunnelStable("setelah idle 35 detik", sessionStartedAtMs)
            val afterIdleBaseline = VelumTunnel.traffic(context)
                ?: throw AssertionError("Statistik tunnel tidak tersedia setelah idle")
            val postIdleTrace = VelumApi.fetchTrace()
            assertTrue(
                "Egress WARP hilang setelah periode idle: " +
                    postIdleTrace.warp + "/" + postIdleTrace.colo,
                VelumTrace.isWarpActive(postIdleTrace)
            )
            assertTrue(
                "Tunnel tidak mengalirkan TX/RX lagi setelah idle",
                waitFor(10_000) {
                    val current = VelumTunnel.traffic(context) ?: return@waitFor false
                    current.txBytes > afterIdleBaseline.txBytes &&
                        current.rxBytes > afterIdleBaseline.rxBytes
                }
            )

            // Activity dipindah ke latar (bukan dihancurkan). VPN foreground harus
            // tetap membawa trafik selama pengguna keluar dari layar utama.
            scenario.moveToState(Lifecycle.State.CREATED)
            assertTrue(
                "Tunnel mati saat MainActivity berada di latar",
                waitFor(8_000) {
                    VelumTunnel.state == Tunnel.State.UP &&
                        (VelumTunnel.traffic(context)?.latestHandshakeMs ?: 0L) > sessionStartedAtMs
                }
            )
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertTunnelStable("setelah kembali dari latar", sessionStartedAtMs)

            // Putuskan melalui kontrol UI agar hook sampel akhir sebelum down diuji.
            scenario.onActivity {
                it.findViewById<Button>(R.id.action).performClick()
            }
            assertTrue(
                "Sesi statistik belum ditutup setelah pengguna memutuskan VPN",
                waitFor(20_000) {
                    VelumTunnel.state != Tunnel.State.UP &&
                        !VelumTrafficSession.snapshot().active
                }
            )
            assertTrue(
                "Statistik akhir sesi hilang setelah disconnect",
                VelumTrafficSession.snapshot().available
            )
            Thread.sleep(1_500)
            assertTrue(
                "Ticker memulai ulang sesi statistik setelah disconnect",
                !VelumTrafficSession.snapshot().active
            )
        }
    }

    private fun assertTunnelStable(stage: String, sessionStartedAtMs: Long) {
        assertTrue(
            "Tunnel tidak lagi UP $stage; state=" + VelumTunnel.state,
            VelumTunnel.state == Tunnel.State.UP
        )
        val stats = VelumTunnel.traffic(context)
            ?: throw AssertionError("Statistik tunnel tidak tersedia $stage")
        assertTrue(
            "Handshake sesi baru hilang $stage: " + stats.latestHandshakeMs,
            stats.latestHandshakeMs > sessionStartedAtMs
        )
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val network = cm.activeNetwork ?: throw AssertionError("Active network hilang $stage")
        val caps = cm.getNetworkCapabilities(network)
            ?: throw AssertionError("NetworkCapabilities hilang $stage")
        assertTrue("Transport VPN hilang $stage", caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
    }

    private fun resolveIpv6(): Inet6Address {
        val executor = Executors.newSingleThreadExecutor()
        try {
            return executor.submit<Inet6Address> {
                InetAddress.getAllByName("www.cloudflare.com")
                    .filterIsInstance<Inet6Address>().firstOrNull()
                    ?: throw AssertionError("Tidak ada record AAAA www.cloudflare.com")
            }.get(20, TimeUnit.SECONDS)
        } finally {
            executor.shutdownNow()
        }
    }

    private fun traceOverIpv6(address: Inet6Address): String {
        val tcp = Socket()
        tcp.connect(InetSocketAddress(address, 443), 15_000)
        val tls = (SSLSocketFactory.getDefault() as SSLSocketFactory)
            .createSocket(tcp, "www.cloudflare.com", 443, true) as SSLSocket
        try {
            tls.soTimeout = 15_000
            val parameters = tls.sslParameters
            parameters.endpointIdentificationAlgorithm = "HTTPS"
            parameters.serverNames = listOf(SNIHostName("www.cloudflare.com"))
            tls.sslParameters = parameters
            tls.startHandshake()
            tls.outputStream.write((
                "GET /cdn-cgi/trace HTTP/1.1\r\n" +
                    "Host: www.cloudflare.com\r\nConnection: close\r\n\r\n"
                ).toByteArray(Charsets.US_ASCII))
            val response = tls.inputStream.bufferedReader().use { it.readText() }
            val split = response.indexOf("\r\n\r\n")
            check(split >= 0) { "Respons trace IPv6 tidak memiliki pemisah header/body" }
            val headers = response.substring(0, split)
            check(headers.startsWith("HTTP/1.1 200") || headers.startsWith("HTTP/1.0 200")) {
                "HTTP trace IPv6 gagal: " + headers.lineSequence().firstOrNull().orEmpty()
            }
            val body = response.substring(split + 4)
            return if (headers.contains("transfer-encoding: chunked", ignoreCase = true)) {
                decodeChunkedBody(body)
            } else {
                body
            }
        } finally {
            tls.close()
        }
    }

    private fun decodeChunkedBody(raw: String): String {
        val out = StringBuilder()
        var offset = 0
        while (offset < raw.length) {
            val end = raw.indexOf("\r\n", offset)
            if (end < 0) break
            val size = raw.substring(offset, end).substringBefore(";").trim().toIntOrNull(16) ?: break
            offset = end + 2
            if (size == 0 || offset + size > raw.length) break
            out.append(raw, offset, offset + size)
            offset += size
            if (raw.startsWith("\r\n", offset)) offset += 2
        }
        return out.toString()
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

        // Log nama sebelum query dikirim; host-side pcap mencari nama unik ini.
        Log.i("VelumVpnIntegration", "DNS_CANARY=" + name)
        DatagramSocket().use { socket ->
            socket.soTimeout = 10_000
            val resolver = InetAddress.getByName("1.1.1.1")
            socket.send(DatagramPacket(query, query.size, resolver, 53))
            val data = ByteArray(2048)
            val packet = DatagramPacket(data, data.size)
            socket.receive(packet)
            assertTrue("Respons DNS canary terlalu pendek", packet.length >= 12)
            val responseId = ((packet.data[packet.offset].toInt() and 0xff) shl 8) or
                (packet.data[packet.offset + 1].toInt() and 0xff)
            assertTrue("ID respons DNS salah", responseId == id)
            val flags = ((packet.data[packet.offset + 2].toInt() and 0xff) shl 8) or
                (packet.data[packet.offset + 3].toInt() and 0xff)
            assertTrue("Paket bukan respons DNS", flags and 0x8000 != 0)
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
