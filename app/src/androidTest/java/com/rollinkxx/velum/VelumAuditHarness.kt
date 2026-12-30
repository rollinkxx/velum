package com.rollinkxx.velum

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import java.io.File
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
    fun log(phase: String, event: String, vararg extra: Pair<String, Any?>) {
        val json = JSONObject()
        json.put("scenario", scenario)
        json.put("phase", phase)
        json.put("event", event)
        json.put("tunnel", VelumTunnel.state.name)
        json.put("handshakeAgeMs", handshakeAgeMs())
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

    // ---------- Kondisi jaringan (dikelola host) ----------

    /*
     * Pemasangan kondisi butuh root, sedangkan proses tes berjalan di domain SELinux
     * aplikasi: `su` ditolak dan logcat pun tidak bisa dibaca dari sini (terbukti pada
     * run 52752517698, penanda host terpasang tetapi tidak terlihat oleh tes). Karena
     * itu komunikasi memakai berkas di data aplikasi: tes menulis permintaan, script
     * host membacanya lewat `run-as`, memasang kondisi, lalu menulis jawaban.
     */

    private fun berkasPermintaan() = File(context.filesDir, "kondisi-permintaan")
    private fun berkasJawaban() = File(context.filesDir, "kondisi-siap")

    /** Meminta host memasang kondisi dan menunggu jawabannya. */
    fun mintaKondisi(kondisi: String, timeoutMs: Long = 90_000): Boolean {
        log("kondisi", "minta", "kondisi" to kondisi)
        berkasJawaban().delete()
        berkasPermintaan().writeText(kondisi)
        val siap = waitFor(timeoutMs) { jawaban() == kondisi }
        log("kondisi", "siap", "kondisi" to kondisi, "aktif" to siap)
        return siap
    }

    /** Meminta host melepas kondisi dan menunggu jawabannya. */
    fun lepasKondisi(kondisi: String, timeoutMs: Long = 60_000): Boolean {
        val target = "lepas:$kondisi"
        log("kondisi", "lepas", "kondisi" to kondisi)
        berkasJawaban().delete()
        berkasPermintaan().writeText(target)
        val lepas = waitFor(timeoutMs) { jawaban() == target }
        log("kondisi", "lepas_selesai", "kondisi" to kondisi, "aktif" to lepas)
        return lepas
    }

    private fun jawaban(): String? =
        runCatching { berkasJawaban().takeIf { it.exists() }?.readText()?.trim() }.getOrNull()

    fun resetState() {
        // Permintaan kondisi yang tertinggal dari skenario sebelumnya tidak boleh
        // langsung dipasang ulang oleh watcher host.
        berkasPermintaan().delete()
        berkasJawaban().delete()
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
