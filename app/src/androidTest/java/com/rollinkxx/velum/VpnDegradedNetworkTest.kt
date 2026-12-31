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
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.UUID

/**
 * Degradasi jaringan (gate rilis `VPN network conditions`).
 *
 * Delay/throttle dipasang dari host lewat emulator console (`adb emu network delay 300`
 * dan `adb emu network speed 50:50`) sebelum kelas ini dijalankan; emulator console
 * TIDAK mendukung packet loss, jadi loss tidak disimulasikan. Kelas ini hanya
 * memverifikasi tunnel tetap UP dan DNS tetap berjalan di bawah delay/throttle.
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
        const val CANARY_TIMEOUT_MS = 10_000

        /** Jeda pendek antarpercobaan agar retransmisi DNS sempat terjadi. */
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
            sendDnsCanary()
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

    /**
     * Canary DNS dengan ulangan terbatas.
     *
     * Satu query UDP bisa hilang di jalur 300 ms/50 kbps sehingga `receive()` timeout;
     * itu kegagalan sesaat, bukan kegagalan perilaku, dan dicoba ulang dengan socket
     * baru. Setiap percobaan dicatat ke log [TAG] beserta RTT terukur dan kode respons
     * DNS, sehingga kegagalan berikutnya bisa dibedakan antara "DNS putus" (timeout
     * penuh, tanpa jawaban) dan "tautan lambat" (jawaban datang tetapi lambat).
     * Kegagalan yang bertahan sampai [CANARY_ATTEMPTS] habis tetap dilempar sebagai
     * [AssertionError]; tidak ada skip dan tidak ada penelanan kegagalan. Tunnel yang
     * turun di antara percobaan langsung menggagalkan tes karena itu kegagalan perilaku.
     */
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
        Log.i(TAG, "DNS_CANARY=" + name)
        var lastError: IOException? = null
        for (attempt in 1..CANARY_ATTEMPTS) {
            val startedNs = System.nanoTime()
            try {
                val answer = exchangeDns(query, id)
                Log.i(
                    TAG,
                    "DNS canary percobaan $attempt/$CANARY_ATTEMPTS sukses: " +
                        "rtt=${answer.rttMs}ms rcode=${answer.rcode}"
                )
                return
            } catch (e: IOException) {
                lastError = e
                val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000
                Log.i(
                    TAG,
                    "DNS canary percobaan $attempt/$CANARY_ATTEMPTS gagal setelah ${elapsedMs}ms: " +
                        e.javaClass.simpleName + ": " + e.message
                )
            }
            if (attempt < CANARY_ATTEMPTS) {
                assertTrue(
                    "Tunnel turun di tengah canary (kegagalan perilaku, bukan canary sesaat)",
                    VelumTunnel.state == Tunnel.State.UP
                )
                Thread.sleep(CANARY_RETRY_DELAY_MS)
            }
        }
        throw AssertionError("DNS canary gagal setelah $CANARY_ATTEMPTS percobaan", lastError)
    }

    /**
     * Satu percobaan canary pada socket baru; timeout/IO dilempar ke pemanggil.
     *
     * Paket apa pun yang datang bukan bukti DNS menjawab, jadi ID transaksi dan bit QR
     * diverifikasi: jawaban asing atau paket rusak di jalur lambat diperlakukan sebagai
     * percobaan gagal (dan diulang), bukan sebagai canary sukses.
     */
    private fun exchangeDns(query: ByteArray, expectedId: Int): DnsAnswer {
        val startedNs = System.nanoTime()
        DatagramSocket().use { socket ->
            socket.soTimeout = CANARY_TIMEOUT_MS
            val resolver = InetAddress.getByName("1.1.1.1")
            socket.send(DatagramPacket(query, query.size, resolver, 53))
            val data = ByteArray(2048)
            val packet = DatagramPacket(data, data.size)
            socket.receive(packet)
            val rttMs = (System.nanoTime() - startedNs) / 1_000_000
            if (packet.length < 12) throw IOException("respons DNS terlalu pendek: ${packet.length} byte")
            val responseId = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
            if (responseId != expectedId) {
                throw IOException("ID transaksi DNS tidak cocok: kirim=$expectedId terima=$responseId")
            }
            if ((data[2].toInt() and 0x80) == 0) throw IOException("paket bukan respons DNS (QR=0)")
            return DnsAnswer(rttMs = rttMs, rcode = data[3].toInt() and 0x0F)
        }
    }

    private data class DnsAnswer(val rttMs: Long, val rcode: Int)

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
