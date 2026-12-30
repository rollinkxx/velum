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
 * Setiap kejadian ditulis ke logcat sebagai satu baris JSON bertag [TAG] sehingga
 * workflow dapat menyusun tabel bukti tanpa menebak dari teks bebas.
 *
 * Sinyal hidup yang dipakai adalah **data nyata lewat tunnel** (kueri DNS UDP ke
 * 1.1.1.1:53), bukan `latestHandshakeMs`: handshake WireGuard hanya diperbarui saat
 * rekey (±120 dtk) atau sesi baru, sehingga handshake segar bukan bukti jalur data
 * hidup dan handshake lama bukan bukti jalur data mati.
 *
 * Setiap kondisi yang dipasang diverifikasi ulang (`iptables -C`, `tc qdisc show`,
 * atau efek nyata pada canary). Tanpa verifikasi itu, tes bisa "lulus" karena
 * kondisinya tidak pernah benar-benar terpasang.
 */
class VelumAuditHarness(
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
    fun dnsCanary(timeoutMs: Int = 3_000): Boolean {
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

    // ---------- Shell ----------

    fun shell(command: String): String {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use { it.readText() }
    }

    /** Menjalankan perintah sebagai root; stderr ikut ditangkap agar kegagalan terlihat. */
    fun root(command: String): String =
        if (rootAvailable) shell("su 0 sh -c ${quote("$command 2>&1")}") else "ROOT_UNAVAILABLE"

    fun ruleInstalled(check: String): Boolean = root(check).isBlank()

    // ---------- Kondisi jaringan ----------

    /**
     * Interface fisik pembawa trafik terenkapsulasi (bukan tun). Dibaca dari
     * `ip -o link show`, bukan ditebak dari nama tetap.
     */
    fun underlyingInterface(): String? {
        val out = shell("ip -o link show")
        val kandidat = Regex("\\d+: (wlan0|eth0|radio0|eth1)[:@]")
            .findAll(out)
            .map { it.groupValues[1] }
            .distinct()
            .toList()
        return kandidat.firstOrNull { dev -> !shell("ip link show $dev").contains("state DOWN") }
    }

    /**
     * Packet loss sungguhan bila kernel mendukung netem; bila tidak, memakai modul
     * `statistic` iptables. Hasil diverifikasi: aturan harus ada DAN canary harus
     * gagal minimal sekali. `null` berarti tidak ada metode loss yang berpengaruh.
     */
    fun applyLoss(percent: Int): String? {
        val dev = underlyingInterface()
        if (dev != null) {
            root("tc qdisc add dev $dev root netem loss $percent%")
            if (root("tc qdisc show dev $dev").contains("netem")) {
                val berpengaruh = (1..8).any { Thread.sleep(400); !dnsCanary() }
                if (berpengaruh) return "tc:$dev:$percent%"
                log("loss", "tc_tanpa_efek", "dev" to dev)
                root("tc qdisc del dev $dev root")
            } else {
                log("loss", "tc_tidak_tersedia", "dev" to dev)
            }
        } else {
            log("loss", "interface_tidak_terdeteksi")
        }

        val probabilitas = percent / 100.0
        val aturan = "iptables -I OUTPUT -p udp -m statistic --mode random " +
            "--probability $probabilitas -j DROP"
        root(aturan)
        val terpasang = ruleInstalled(
            "iptables -C OUTPUT -p udp -m statistic --mode random " +
                "--probability $probabilitas -j DROP"
        )
        if (terpasang) {
            val berpengaruh = (1..8).any { Thread.sleep(400); !dnsCanary() }
            if (berpengaruh) return "iptables-statistic:$percent%"
            log("loss", "statistic_tanpa_efek", "probabilitas" to probabilitas)
            root("iptables -D OUTPUT -p udp -m statistic --mode random " +
                "--probability $probabilitas -j DROP")
        } else {
            log("loss", "statistic_tidak_tersedia")
        }
        return null
    }

    fun clearLoss() {
        underlyingInterface()?.let { dev -> root("tc qdisc del dev $dev root") }
        for (probabilitas in listOf("0.6", "0.5", "0.4")) {
            root("iptables -D OUTPUT -p udp -m statistic --mode random " +
                "--probability $probabilitas -j DROP")
        }
    }

    /**
     * Memutus seluruh jalur UDP ke rentang ingress WARP (IPv4 consumer /24 dan
     * IPv6 /48), bukan satu alamat: endpoint efektif dapat berpindah host selama
     * pengujian, dan memblokir satu IP membuat blackhole tampak "tidak berpengaruh".
     */
    fun blackholeWarp(): Boolean {
        if (!rootAvailable) return false
        root("iptables -I OUTPUT -p udp -d 162.159.192.0/24 -j DROP")
        root("ip6tables -I OUTPUT -p udp -d 2606:4700:d0::/48 -j DROP")
        val v4 = ruleInstalled("iptables -C OUTPUT -p udp -d 162.159.192.0/24 -j DROP")
        val mati = waitFor(20_000) { !dnsCanary() }
        log("blackhole", "terpasang", "v4" to v4, "data_mati" to mati)
        return v4 && mati
    }

    fun clearBlackholeWarp() {
        root("iptables -D OUTPUT -p udp -d 162.159.192.0/24 -j DROP")
        root("ip6tables -D OUTPUT -p udp -d 2606:4700:d0::/48 -j DROP")
    }

    /**
     * Tautan yang berkedip: 3 dtk putus, 2 dtk hidup, berulang. Dipakai bila packet
     * loss tidak dapat dipasang; efeknya tetap "koneksi tidak stabil", bukan sepi tes.
     */
    fun flakyLink(siklus: Int): Int {
        var sukses = 0
        var total = 0
        repeat(siklus) {
            root("iptables -I OUTPUT -p udp -d 162.159.192.0/24 -j DROP")
            root("ip6tables -I OUTPUT -p udp -d 2606:4700:d0::/48 -j DROP")
            Thread.sleep(3_000)
            root("iptables -D OUTPUT -p udp -d 162.159.192.0/24 -j DROP")
            root("ip6tables -D OUTPUT -p udp -d 2606:4700:d0::/48 -j DROP")
            total++
            if (dnsCanary()) sukses++
            Thread.sleep(2_000)
        }
        return if (total == 0) -1 else sukses
    }

    fun blockDns(): Boolean {
        root("iptables -I OUTPUT -p udp --dport 53 -j DROP")
        root("iptables -I OUTPUT -p tcp --dport 53 -j DROP")
        val terpasang = ruleInstalled("iptables -C OUTPUT -p udp --dport 53 -j DROP")
        val mati = waitFor(15_000) { !dnsCanary() }
        return terpasang && mati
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
        clearBlackholeWarp()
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
