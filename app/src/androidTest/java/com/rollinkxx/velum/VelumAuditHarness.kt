package com.rollinkxx.velum

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.wireguard.android.backend.Tunnel
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.UUID

/**
 * Harness audit stabilitas koneksi.
 *
 * Setiap kejadian ditulis ke logcat sebagai satu baris JSON berawalan tag [TAG] sehingga
 * workflow dapat mengubahnya menjadi tabel bukti tanpa menebak dari teks bebas.
 *
 * Sinyal hidup yang dipakai adalah **data nyata lewat tunnel** (kueri DNS UDP ke
 * 1.1.1.1:53), bukan `latestHandshakeMs`: handshake WireGuard hanya diperbarui saat
 * rekey (±120 dtk) atau sesi baru, sehingga handshake segar bukan bukti jalur data
 * hidup dan handshake lama bukan bukti jalur data mati.
 */
internal class VelumAuditHarness(
    private val context: Context,
    private val scenario: String
) {
    val rootAvailable: Boolean by lazy {
        runCatching { shell("su 0 id").contains("uid=0") }.getOrDefault(false)
    }

    fun log(phase: String, event: String, vararg extra: Pair<String, Any?>) {
        val json = JSONObject()
        json.put("scenario", scenario)
        json.put("phase", phase)
        json.put("event", event)
        json.put("tunnel", VelumTunnel.state.name)
        json.put("handshakeAgeMs", handshakeAgeMs())
        json.put("root", rootAvailable)
        extra.forEach { (key, value) -> json.put(key, value) }
        Log.i(TAG, json.toString())
    }

    fun handshakeAgeMs(): Long {
        val latest = runCatching { VelumTunnel.traffic(context)?.latestHandshakeMs }.getOrNull() ?: return -1L
        if (latest <= 0L) return -1L
        return System.currentTimeMillis() - latest
    }

    fun tunnelUp(): Boolean = VelumTunnel.state == Tunnel.State.UP

    /** Kueri DNS lewat tunnel; `true` berarti jalur data end-to-end hidup. */
    fun dnsCanary(timeoutMs: Int = 5_000): Boolean {
        val name = "audit-" + UUID.randomUUID().toString().replace("-", "") + ".invalid"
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
        return try {
            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMs
                socket.send(DatagramPacket(query, query.size, InetAddress.getByName("1.1.1.1"), 53))
                val data = ByteArray(2048)
                val packet = DatagramPacket(data, data.size)
                socket.receive(packet)
                packet.length >= 12
            }
        } catch (_: Exception) {
            false
        }
    }

    /** Waktu sampai [probe] benar, atau -1 bila melewati [timeoutMs]. */
    fun measureUntil(timeoutMs: Long, pollMs: Long = 500L, probe: () -> Boolean): Long {
        val started = SystemClock.elapsedRealtime()
        val deadline = started + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (probe()) return SystemClock.elapsedRealtime() - started
            Thread.sleep(pollMs)
        }
        return if (probe()) SystemClock.elapsedRealtime() - started else -1L
    }

    fun waitFor(timeoutMs: Long, probe: () -> Boolean): Boolean = measureUntil(timeoutMs, probe = probe) >= 0

    // ---------- Aksi kondisi jaringan ----------

    fun shell(command: String): String {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use { it.readText() }
    }

    fun root(command: String): String =
        if (rootAvailable) shell("su 0 sh -c ${quote(command)}") else "ROOT_UNAVAILABLE"

    /** Interface fisik yang membawa trafik terenkapsulasi (bukan tun). */
    fun underlyingInterface(): String? {
        val candidates = listOf("wlan0", "eth0", "radio0", "eth1")
        return candidates.firstOrNull { dev ->
            val out = shell("ip link show $dev 2>/dev/null")
            out.contains("state UP") || out.contains("<") && out.contains(",UP")
        }
    }

    /** Mengembalikan metode yang benar-benar terpasang, atau `null` bila tidak ada. */
    fun applyLoss(percent: Int): String? {
        val dev = underlyingInterface()
        if (dev != null) {
            val tc = root("tc qdisc add dev $dev root netem loss $percent%")
            if (root("tc qdisc show dev $dev").contains("netem")) return "tc:$dev:$percent%"
            if (tc.isNotBlank()) log("loss", "tc_gagal", "dev" to dev, "output" to tc)
        }
        val stat = root(
            "iptables -I OUTPUT -p udp -m statistic --mode random --probability " +
                (percent / 100.0) + " -j DROP"
        )
        if (stat.isBlank()) return "iptables-statistic:$percent%"
        log("loss", "statistic_gagal", "output" to stat)
        return null
    }

    fun clearLoss() {
        underlyingInterface()?.let { dev -> root("tc qdisc del dev $dev root") }
        root("iptables -D OUTPUT -p udp -m statistic --mode random --probability 0.6 -j DROP")
        root("iptables -D OUTPUT -p udp -m statistic --mode random --probability 0.5 -j DROP")
        root("iptables -D OUTPUT -p udp -m statistic --mode random --probability 0.4 -j DROP")
    }

    /** Membuang semua paket UDP ke endpoint WARP aktif. `null` bila endpoint tak terbaca. */
    fun blackholeEndpoint(): String? {
        val host = runCatching {
            Prefs.of(context).effectiveEndpoint?.let(VelumFormat::hostPart)
        }.getOrNull() ?: return null
        val tool = if (VelumFormat.isIpv6(host)) "ip6tables" else "iptables"
        val out = root("$tool -I OUTPUT -p udp -d $host -j DROP")
        return if (out.isBlank()) host else null
    }

    fun clearEndpointBlackhole(host: String) {
        val tool = if (VelumFormat.isIpv6(host)) "ip6tables" else "iptables"
        root("$tool -D OUTPUT -p udp -d $host -j DROP")
    }

    fun blockDns(): Boolean {
        val udp = root("iptables -I OUTPUT -p udp --dport 53 -j DROP")
        val tcp = root("iptables -I OUTPUT -p tcp --dport 53 -j DROP")
        return udp.isBlank() && tcp.isBlank()
    }

    fun unblockDns() {
        root("iptables -D OUTPUT -p udp --dport 53 -j DROP")
        root("iptables -D OUTPUT -p tcp --dport 53 -j DROP")
    }

    /** Membersihkan semua perubahan jaringan yang mungkin tertinggal dari tes sebelumnya. */
    fun cleanupNetworkConditions() {
        if (!rootAvailable) return
        clearLoss()
        unblockDns()
        runCatching {
            val endpoint = Prefs.of(context).effectiveEndpoint?.let(VelumFormat::hostPart)
            if (endpoint != null) clearEndpointBlackhole(endpoint)
        }
        root("iptables -D OUTPUT -p udp -d 162.159.192.1 -j DROP")
    }

    fun resetState() {
        runCatching { VelumTunnel.cancelIntent(Prefs.of(context)) }
        runCatching { ReconnectMonitor.stop(context) }
        runCatching { VelumTunnel.down(context) }
        waitFor(20_000) { VelumTunnel.state != Tunnel.State.UP }
        runCatching { VelumApi.unregister(Prefs.of(context)) }
        val prefs = Prefs.of(context)
        prefs.clear()
        prefs.wasUp = false
        shell("appops set ${context.packageName} ACTIVATE_VPN allow")
    }

    private fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    companion object {
        const val TAG = "VelumAudit"
    }
}
