package com.rollinkxx.velum

import android.app.admin.DevicePolicyManager
import android.os.Build
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.ParcelFileDescriptor
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wireguard.android.backend.Tunnel
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference
import android.util.Log
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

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
        clearAlwaysOnLockdown()
        val prefs = runCatching { Prefs.of(context) }.getOrNull()
        if (prefs != null) runCatching { VelumTunnel.cancelIntent(prefs) }
        runCatching { ReconnectMonitor.stop(context) }
        runCatching { VelumTunnel.down(context) }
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
                "handshake WireGuard tidak terjadi dalam 120 detik",
                TestSupport.waitFor(120_000) {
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
                "lalu lintas IPv4 aplikasi tidak lewat WARP (warp=" + trace.warp + ", colo=" + trace.colo + ")",
                VelumFormat.isWarpActive(trace)
            )

            // Pastikan resolver yang dipasang VpnService adalah resolver WARP.
            // Ini memverifikasi konfigurasi DNS aktif; bukan packet capture untuk
            // membuktikan tidak ada paket DNS yang bocor ke ISP.
            val connectivity = context.getSystemService(ConnectivityManager::class.java)
            val activeNetwork = connectivity.activeNetwork
                ?: throw AssertionError("tidak ada active network setelah VPN tersambung")
            val capabilities = connectivity.getNetworkCapabilities(activeNetwork)
                ?: throw AssertionError("network capabilities tidak tersedia")
            assertTrue(
                "active network bukan transport VPN",
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            )
            val linkProperties = connectivity.getLinkProperties(activeNetwork)
                ?: throw AssertionError("LinkProperties VPN tidak tersedia")
            val dnsServers = linkProperties.dnsServers.mapNotNull { it.hostAddress?.substringBefore("%") }.toSet()
            assertTrue(
                "resolver DNS VPN tidak sesuai: " + dnsServers,
                dnsServers.containsAll(setOf("1.1.1.1", "1.0.0.1"))
            )

            // Resolusi nama harus berhasil dan koneksi dipaksa memakai alamat IPv6
            // yang dipilih. TLS tetap memvalidasi hostname Cloudflare melalui SNI.
            Log.i("VelumLeakTest", "STEP=resolve_cloudflare_aaaa_start")
            val ipv6Address = resolveCloudflareIpv6()
            Log.i("VelumLeakTest", "STEP=resolve_cloudflare_aaaa_complete address=${ipv6Address.hostAddress}")
            val ipv6Trace = VelumFormat.parseTrace(traceTextOverIpv6(ipv6Address))
            assertTrue(
                "egress IPv6 tidak menunjukkan WARP (address=" + ipv6Address.hostAddress +
                    ", warp=" + ipv6Trace.warp + ", colo=" + ipv6Trace.colo + ")",
                VelumFormat.isWarpActive(ipv6Trace)
            )

            // A unique DNS canary is sent by the app while VPN is active. The
            // host-side tcpdump in leak-emulator.yml checks that the exact query
            // name never appears in cleartext UDP/53 leaving the GitHub runner.
            // The pcap and canary log are retained together for independent review.
            sendDnsCanaryThroughVpn()
        }
    }

    @Test
    fun disconnectRemovesVpnRoutesAndBootReceiverCanRestoreRegisteredTunnel() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            connectWithUi(scenario)
            val prefs = Prefs.of(context)
            assertTrue("successful connection must persist wasUp", prefs.wasUp)
            assertTrue("WARP registration must be present", prefs.isRegistered)
            disconnectWithUi(scenario)
            assertNoVpnRouteOrTransport()

            // Re-arm persisted intent to model state after reboot. adb shell sends
            // the protected broadcast so Android supplies a real PendingResult to goAsync().
            assertTrue("could not persist boot intent", prefs.setWasUpDurable(true))
            val receiver = context.packageName + "/com.rollinkxx.velum.BootReceiver"
            val output = shell("am broadcast -a android.intent.action.BOOT_COMPLETED -n " + receiver)
            assertFalse("BOOT_COMPLETED broadcast failed: " + output, output.contains("Error", true))
            assertTrue(
                "BootReceiver did not record BOOT_OK after a real WARP reconnect",
                TestSupport.waitFor(180_000) {
                    val boot = VelumDiagnostics.decodeBoot(prefs.bootRecord)
                    boot?.outcome == VelumDiagnostics.BOOT_OK &&
                        VelumTunnel.state == Tunnel.State.UP &&
                        (VelumTunnel.traffic(context)?.latestHandshakeMs ?: 0L) > 0L
                }
            )
            assertEquals(VelumDiagnostics.BOOT_OK, VelumDiagnostics.decodeBoot(prefs.bootRecord)?.outcome)
            assertTrue("reconnect monitor must be active after boot recovery", ReconnectMonitor.isActive)
        }
    }

    @Test
    fun alwaysOnLockdownBlocksSeparateTestAppUidWhenVpnServiceIsUnavailable() {
        assumeTrue("Always-on/lockdown test requires Android API 29+", Build.VERSION.SDK_INT >= 29)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val dpcPackage = InstrumentationRegistry.getInstrumentation().context.packageName
            assertFalse("androidTest package must differ from VPN app package", dpcPackage == context.packageName)
            val dpcService = dpcPackage + "/com.rollinkxx.velum.VelumTestDeviceAdminService"
            val configNonce = UUID.randomUUID().toString().replace("-", "")
            // Configure Always-on/lockdown while the VPN is down. Android rejects
            // changing this policy while a VPN session is already active.
            shell(
                "am startservice -n '" + dpcService + "' " +
                    "-a com.rollinkxx.velum.TEST_CONFIGURE_LOCKDOWN " +
                    "--es vpnPackage " + context.packageName + " --es nonce " + configNonce
            )
            assertTrue(
                "test Device Owner could not configure Always-on + lockdown",
                TestSupport.waitFor(15_000) {
                    shell("logcat -d -s VelumTestDpc:V")
                        .contains("LOCKDOWN_CONFIGURED[" + configNonce + "]=true")
                }
            )
            connectWithUi(scenario)
            assertTrue(
                "Velum VpnService did not observe Always-on and lockdown enabled",
                TestSupport.waitFor(15_000) {
                    val state = VelumTunnel.alwaysOnState()
                    state?.alwaysOn == true && state.lockdown
                }
            )
            assertEquals(
                "separate androidTest UID should reach network through active VPN",
                "CONNECTED",
                dpcNetworkProbe(dpcService, "before-" + configNonce)
            )
            val vpnServiceComponent =
                context.packageName + "/com.wireguard.android.backend.GoBackend\$VpnService"
            val disableOutput = shell("pm disable-user --user 0 '" + vpnServiceComponent + "'")
            assertFalse("could not disable VPN service component: " + disableOutput, disableOutput.contains("Error", true))
            assertTrue(
                "lockdown did not block separate androidTest UID after VpnService stopped",
                TestSupport.waitFor(20_000) {
                    dpcNetworkProbe(dpcService, "after-" + configNonce).startsWith("BLOCKED:")
                }
            )
        }
    }

    private fun connectWithUi(scenario: ActivityScenario<MainActivity>) {
        Log.i("VelumLeakTest", "STEP=connect_ui_start")
        repeat(2) { attempt ->
            if (VelumTunnel.state != Tunnel.State.UP) {
                scenario.onActivity { it.findViewById<Button>(R.id.toggle).performClick() }
            }
            val up = TestSupport.waitFor(90_000) { VelumTunnel.state == Tunnel.State.UP }
            val handshake = up && TestSupport.waitFor(120_000) {
                (VelumTunnel.traffic(context)?.latestHandshakeMs ?: 0L) > 0L
            }
            if (up && handshake) {
                Log.i("VelumLeakTest", "STEP=handshake_complete")
                return
            }
            Log.w("VelumLeakTest", "STEP=handshake_retry attempt=${attempt + 1} up=$up")
            if (VelumTunnel.state == Tunnel.State.UP) {
                scenario.onActivity { it.findViewById<Button>(R.id.toggle).performClick() }
                TestSupport.waitFor(30_000) { VelumTunnel.state == Tunnel.State.DOWN }
            }
        }
        throw AssertionError("WireGuard handshake did not complete after 2 attempts")
    }

    private fun disconnectWithUi(scenario: ActivityScenario<MainActivity>) {
        val enabled = AtomicReference(false)
        assertTrue("disconnect control did not become enabled", TestSupport.waitFor(30_000) {
            scenario.onActivity { enabled.set(it.findViewById<Button>(R.id.toggle).isEnabled) }
            enabled.get()
        })
        scenario.onActivity { it.findViewById<Button>(R.id.toggle).performClick() }
        assertTrue("disconnect did not clear tunnel, persisted intent and reconnect monitor",
            TestSupport.waitFor(30_000) {
                VelumTunnel.state == Tunnel.State.DOWN && !Prefs.of(context).wasUp &&
                    !ReconnectMonitor.isActive
            })
    }

    private fun assertNoVpnRouteOrTransport() {
        val v4 = shell("ip route show table all")
        val v6 = shell("ip -6 route show table all")
        assertFalse("IPv4 default route still points through VPN: " + v4,
            Regex("default.*dev (tun|wg)[0-9]*").containsMatchIn(v4))
        assertFalse("IPv6 default route still points through VPN: " + v6,
            Regex("default.*dev (tun|wg)[0-9]*").containsMatchIn(v6))
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val active = connectivity.activeNetwork
        val capabilities = active?.let(connectivity::getNetworkCapabilities)
        assertFalse("active network still reports VPN transport after disconnect",
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true)
    }

    private fun dpcNetworkProbe(component: String, nonce: String): String {
        shell("am startservice -n '" + component + "' " +
            "-a com.rollinkxx.velum.TEST_PROBE_NETWORK --es nonce " + nonce)
        var result: String? = null
        assertTrue("Device Owner network probe did not finish for " + nonce, TestSupport.waitFor(12_000) {
            result = shell("logcat -d -s VelumTestDpc:V")
                .lineSequence()
                .lastOrNull { it.contains("LOCKDOWN_PROBE[" + nonce + "]=") }
                ?.substringAfter("LOCKDOWN_PROBE[" + nonce + "]=")?.trim()
            result != null
        })
        return result.orEmpty()
    }

    private fun clearAlwaysOnLockdown() {
        val dpcPackage = InstrumentationRegistry.getInstrumentation().context.packageName
        val dpcService = dpcPackage + "/com.rollinkxx.velum.VelumTestDeviceAdminService"
        val nonce = UUID.randomUUID().toString().replace("-", "")
        runCatching {
            shell("am startservice -n '" + dpcService + "' " +
                "-a com.rollinkxx.velum.TEST_CLEAR_LOCKDOWN --es nonce " + nonce)
            TestSupport.waitFor(10_000) {
                shell("logcat -d -s VelumTestDpc:V").contains("LOCKDOWN_CLEARED[" + nonce + "]=true")
            }
        }
        val vpnServiceComponent =
            context.packageName + "/com.wireguard.android.backend.GoBackend\$VpnService"
        runCatching { shell("pm enable --user 0 '" + vpnServiceComponent + "'") }
    }

    /**
     * Android's synchronous InetAddress resolver has no caller-supplied timeout.
     * Bound this network-dependent test so a broken VPN DNS path cannot hang CI.
     */
    private fun resolveCloudflareIpv6(): Inet6Address {
        val executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, "velum-test-dns").apply { isDaemon = true }
        }
        try {
            return executor.submit<Inet6Address> {
                InetAddress.getAllByName("www.cloudflare.com")
                    .filterIsInstance<Inet6Address>()
                    .firstOrNull()
                    ?: throw AssertionError("www.cloudflare.com tidak memiliki AAAA yang dapat dipakai")
            }.get(20, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            throw AssertionError("DNS AAAA www.cloudflare.com tidak merespons dalam 20 detik", e)
        } finally {
            executor.shutdownNow()
        }
    }

    private fun shell(command: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }


    private fun sendDnsCanaryThroughVpn() {
        val canary = "velum-${UUID.randomUUID().toString().replace("-", "")}.invalid"
        val id = java.security.SecureRandom().nextInt(0x1_0000)
        val query = buildDnsQuery(id, canary)
        Log.i("VelumLeakTest", "DNS_CANARY=$canary")

        DatagramSocket().use { socket ->
            socket.soTimeout = 10_000
            val resolver = InetAddress.getByName("1.1.1.1")
            socket.send(DatagramPacket(query, query.size, resolver, 53))

            val buffer = ByteArray(2048)
            val response = DatagramPacket(buffer, buffer.size)
            socket.receive(response)
            assertTrue("respons DNS terlalu pendek", response.length >= 12)
            val responseId = ((response.data[response.offset].toInt() and 0xff) shl 8) or
                (response.data[response.offset + 1].toInt() and 0xff)
            assertEquals("DNS response ID tidak sesuai", id, responseId)
            val flags = ((response.data[response.offset + 2].toInt() and 0xff) shl 8) or
                (response.data[response.offset + 3].toInt() and 0xff)
            assertTrue("paket yang diterima bukan DNS response", flags and 0x8000 != 0)
        }
    }

    private fun buildDnsQuery(id: Int, name: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeShort(id)
            out.writeShort(0x0100) // standard query, recursion desired
            out.writeShort(1) // QDCOUNT
            out.writeShort(0) // ANCOUNT
            out.writeShort(0) // NSCOUNT
            out.writeShort(0) // ARCOUNT
            name.split('.').forEach { label ->
                val encoded = label.toByteArray(Charsets.US_ASCII)
                require(encoded.isNotEmpty() && encoded.size <= 63)
                out.writeByte(encoded.size)
                out.write(encoded)
            }
            out.writeByte(0)
            out.writeShort(1) // QTYPE=A
            out.writeShort(1) // QCLASS=IN
        }
        return bytes.toByteArray()
    }

    /**
     * Resolves a Cloudflare AAAA record, then connects to that exact IPv6 address.
     * The TLS peer name and SNI stay www.cloudflare.com, so certificate validation
     * remains enabled while the test proves IPv6 egress rather than Happy Eyeballs.
     */
    private fun traceTextOverIpv6(address: Inet6Address): String {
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
            tls.outputStream.write(
                (
                    "GET /cdn-cgi/trace HTTP/1.1\r\n" +
                        "Host: www.cloudflare.com\r\n" +
                        "Connection: close\r\n\r\n"
                    ).toByteArray(Charsets.US_ASCII)
            )
            val response = tls.inputStream.bufferedReader().use { it.readText() }
            val separator = response.indexOf("\r\n\r\n")
            check(separator >= 0) { "respons HTTP IPv6 tidak memiliki pemisah header/body" }
            val headers = response.substring(0, separator)
            check(headers.startsWith("HTTP/1.1 200") || headers.startsWith("HTTP/1.0 200")) {
                "trace IPv6 gagal: " + headers.lineSequence().firstOrNull().orEmpty()
            }
            val body = response.substring(separator + 4)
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
        val output = StringBuilder()
        var offset = 0
        while (offset < raw.length) {
            val lineEnd = raw.indexOf("\r\n", offset)
            if (lineEnd < 0) break
            val size = raw.substring(offset, lineEnd).substringBefore(";").trim().toIntOrNull(16) ?: break
            offset = lineEnd + 2
            if (size == 0) break
            if (offset + size > raw.length) break
            output.append(raw, offset, offset + size)
            offset += size
            if (raw.startsWith("\r\n", offset)) offset += 2
        }
        return output.toString()
    }

    companion object {
        /** Device Owner must be released before Gradle uninstalls the test APK. */
        @JvmStatic
        @AfterClass
        fun clearTestDeviceOwner() {
            val testContext = InstrumentationRegistry.getInstrumentation().context
            val dpm = testContext.getSystemService(DevicePolicyManager::class.java)
            runCatching { dpm.clearDeviceOwnerApp(testContext.packageName) }
        }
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
