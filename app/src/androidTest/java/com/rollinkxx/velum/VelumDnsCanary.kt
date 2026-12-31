package com.rollinkxx.velum

import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.security.SecureRandom
import java.util.UUID

/**
 * Canary DNS bersama untuk tes kondisi jaringan.
 *
 * Satu kueri UDP ke 1.1.1.1:53 lewat tunnel membuktikan jalur data end-to-end hidup
 * sekaligus mengukur latensinya. RTT yang terukur adalah satu-satunya bukti bahwa
 * tautan memang terdegradasi: profil shaping yang diklaim di sisi host bisa saja
 * tidak pernah terpasang, dan tanpa ambang RTT tes akan tetap hijau pada tautan normal.
 */
internal object VelumDnsCanary {
    data class Hasil(val rttMs: Long, val rcode: Int)

    /**
     * Satu percobaan canary pada socket baru; timeout/IO dilempar ke pemanggil.
     *
     * Paket apa pun yang datang bukan bukti DNS menjawab, jadi ID transaksi dan bit QR
     * diverifikasi: jawaban asing atau paket rusak di jalur lambat diperlakukan sebagai
     * percobaan gagal (dan diulang oleh [jalankan]), bukan sebagai canary sukses.
     */
    fun kirim(tag: String, timeoutMs: Long): Hasil {
        val name = "velum-" + UUID.randomUUID().toString().replace("-", "") + ".invalid"
        val id = SecureRandom().nextInt(0x10000)
        val query = ByteArrayOutputStream().apply {
            DataOutputStream(this).use { out ->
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
        Log.i(tag, "DNS_CANARY=$name")
        val startedNs = System.nanoTime()
        DatagramSocket().use { socket ->
            socket.soTimeout = timeoutMs.toInt()
            val resolver = InetAddress.getByName("1.1.1.1")
            socket.send(DatagramPacket(query, query.size, resolver, 53))
            val data = ByteArray(2048)
            val packet = DatagramPacket(data, data.size)
            socket.receive(packet)
            val rttMs = (System.nanoTime() - startedNs) / 1_000_000
            if (packet.length < 12) throw IOException("respons DNS terlalu pendek: ${packet.length} byte")
            val responseId = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
            if (responseId != id) {
                throw IOException("ID transaksi DNS tidak cocok: kirim=$id terima=$responseId")
            }
            if ((data[2].toInt() and 0x80) == 0) throw IOException("paket bukan respons DNS (QR=0)")
            return Hasil(rttMs = rttMs, rcode = data[3].toInt() and 0x0F)
        }
    }

    /**
     * Canary DNS dengan ulangan terbatas.
     *
     * Satu query UDP bisa hilang di jalur lambat sehingga `receive()` timeout; itu
     * kegagalan sesaat, bukan kegagalan perilaku, dan dicoba ulang dengan socket baru.
     * Setiap percobaan dicatat ke log [tag] beserta RTT terukur dan kode respons DNS,
     * sehingga kegagalan berikutnya bisa dibedakan antara "DNS putus" (timeout penuh,
     * tanpa jawaban) dan "tautan lambat" (jawaban datang tetapi lambat).
     *
     * [rttMinimumMs] menuntut tautan benar-benar terdegradasi: percobaan sukses yang
     * lebih cepat dari ambang dilempar sebagai [AssertionError] karena artinya shaping
     * tidak diterapkan dan tautan yang diuji bukan tautan yang diklaim. Parameter ini
     * **hanya sah untuk profil latensi**; pada profil packet loss RTT tidak naik, jadi
     * ambang apa pun akan merah pada tautan yang justru terdegradasi — biarkan `null`
     * di sana. [syaratTunnelUp] diperiksa sebelum jeda antarpercobaan; tunnel yang turun
     * di tengah canary adalah kegagalan perilaku. Kegagalan yang bertahan sampai
     * [percobaan] habis juga [AssertionError]; tidak ada skip dan tidak ada penelanan
     * kegagalan.
     */
    fun jalankan(
        tag: String,
        percobaan: Int,
        timeoutMs: Long,
        jedaMs: Long,
        rttMinimumMs: Long?,
        syaratTunnelUp: (() -> Boolean)?
    ) {
        var lastError: IOException? = null
        for (attempt in 1..percobaan) {
            val startedNs = System.nanoTime()
            try {
                val hasil = kirim(tag, timeoutMs)
                Log.i(
                    tag,
                    "DNS canary percobaan $attempt/$percobaan sukses: " +
                        "rtt=${hasil.rttMs}ms rcode=${hasil.rcode}"
                )
                if (rttMinimumMs != null && hasil.rttMs < rttMinimumMs) {
                    throw AssertionError(
                        "HARNESS-SHAPING: RTT canary DNS ${hasil.rttMs}ms di bawah ambang degradasi " +
                            "${rttMinimumMs}ms: shaping tidak diterapkan / tautan tidak benar-benar " +
                            "terdegradasi, jadi nilai ini konsisten dengan tautan normal (kegagalan " +
                            "harness, bukan produk)"
                    )
                }
                return
            } catch (e: IOException) {
                lastError = e
                val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000
                Log.i(
                    tag,
                    "DNS canary percobaan $attempt/$percobaan gagal setelah ${elapsedMs}ms: " +
                        e.javaClass.simpleName + ": " + e.message
                )
            }
            if (attempt < percobaan) {
                if (syaratTunnelUp != null) {
                    if (!syaratTunnelUp()) {
                        throw AssertionError(
                            "Tunnel turun di tengah canary (kegagalan perilaku, bukan canary sesaat)"
                        )
                    }
                }
                Thread.sleep(jedaMs)
            }
        }
        throw AssertionError("DNS canary gagal setelah $percobaan percobaan", lastError)
    }
}
