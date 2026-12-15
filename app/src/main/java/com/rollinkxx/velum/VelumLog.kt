package com.rollinkxx.velum

import android.util.Log
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Pembungkus tipis `android.util.Log` dengan dua tujuan nyata:
 *
 * 1. **Level sensitif mati total di build yang dibagikan.** [d] dan [i] hanya menyala
 *    bila `BuildConfig.DEBUG` true; pada release/preview keduanya no-op sebelum pesan
 *    sempat dirangkai ke platform. Data yang kini diletakkan di level ini — alamat IP
 *    endpoint hasil proba, host yang terbukti handshake, peristiwa sesi — tidak boleh
 *    bocor ke logcat perangkat pengguna (logcat bisa dibaca aplikasi lain dengan izin
 *    khusus dan oleh siapa pun yang memegang perangkat dengan adb).
 * 2. **Bisa diuji di JVM.** `android.util.Log` tidak ada di unit test JVM, jadi tujuan
 *    akhir ([sink]) dapat diganti dengan penadah buatan; aturan mati/hidupnya diuji di
 *    [VelumLogTest] tanpa perangkat.
 *
 * [w] dan [e] menyala di SEMUA build: keduanya hanya dipakai untuk kegagalan yang tidak
 * memuat data sensitif, dan maintainer menguji di perangkat tanpa adb — mematikan satu-
 * satunya jejak kegagalan di build rilis akan membuat diagnosis mustahil. Ini penyimpangan
 * sadar dari kaidah populer "hapus semua log di rilis"; pelengkapnya, `proguard-rules.pro`
 * tetap membuang `Log.d`/`Log.v` pada varian yang diperkecil sebagai lapis kedua.
 */
object VelumLog {

    internal const val LEVEL_D = 3
    internal const val LEVEL_I = 4
    internal const val LEVEL_W = 5
    internal const val LEVEL_E = 6

    /**
     * Apakah level sensitif ([d]/[i]) menyala — bawaan: hanya build debug.
     * `internal` supaya unit test dapat membalikkannya tanpa refleksi.
     */
    @Volatile
    internal var verboseEnabled: Boolean = BuildConfig.DEBUG

    /** Stack trace hanya boleh masuk logcat pada build debug. */
    @Volatile
    internal var errorDetailsEnabled: Boolean = BuildConfig.DEBUG

    /**
     * Tujuan akhir setiap pesan. Bawaannya platform `android.util.Log`; unit test
     * menggantinya dengan penadah (JVM tidak punya `android.util.Log`, dan tidak akan
     * pernah mengeksekusi bawaan ini selama diganti lebih dulu).
     */
    internal var sink: (level: Int, tag: String, message: String, tr: Throwable?) -> Unit =
        { level, tag, message, tr -> platformLog(level, tag, message, tr) }

    private val ringLock = Any()
    private var ring: ArrayDeque<String>? = null
    private var ringCapacity = 0

    /**
     * Mengaktifkan ring peristiwa in-memory. Dipanggil sekali saat proses mulai
     * (lihat [VelumTunnel]); tanpa ini tidak ada alokasi dan tidak ada perubahan
     * perilaku pada unit test lama.
     */
    fun installRing(capacity: Int = 200) {
        require(capacity > 0) { "kapasitas ring harus > 0" }
        synchronized(ringLock) {
            ring = ArrayDeque(capacity)
            ringCapacity = capacity
        }
    }

    /** Peristiwa terakhir, terlama → terbaru; maksimal [limit] baris. */
    fun recent(limit: Int = 20): List<String> {
        if (limit <= 0) return emptyList()
        return synchronized(ringLock) {
            val r = ring ?: return@synchronized emptyList()
            val from = (r.size - limit).coerceAtLeast(0)
            r.drop(from)
        }
    }

    private fun record(level: Int, tag: String, message: String, tr: Throwable?) {
        val line = buildString {
            append(SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()))
            append(' ')
            append(
                when (level) {
                    LEVEL_D -> "D"
                    LEVEL_I -> "I"
                    LEVEL_W -> "W"
                    else -> "E"
                }
            )
            append(' ').append(tag).append(": ").append(message)
            if (tr != null) append(" (").append(tr.javaClass.simpleName).append(')')
        }
        synchronized(ringLock) {
            val r = ring ?: return
            if (r.size >= ringCapacity) r.removeFirst()
            r.addLast(line)
        }
    }

    private fun platformLog(level: Int, tag: String, message: String, tr: Throwable?) {
        when (level) {
            LEVEL_D -> if (tr == null) Log.d(tag, message) else Log.d(tag, message, tr)
            LEVEL_I -> if (tr == null) Log.i(tag, message) else Log.i(tag, message, tr)
            LEVEL_W -> if (tr == null) Log.w(tag, message) else Log.w(tag, message, tr)
            else -> if (tr == null) Log.e(tag, message) else Log.e(tag, message, tr)
        }
    }

    /** Debug — detail diagnostik (boleh memuat endpoint/IP); mati di build non-debug. */
    fun d(tag: String, message: String, tr: Throwable? = null) {
        if (verboseEnabled) {
            record(LEVEL_D, tag, message, tr)
            sink(LEVEL_D, tag, message, tr)
        }
    }

    /** Info — peristiwa umum aplikasi; mati di build non-debug. */
    fun i(tag: String, message: String, tr: Throwable? = null) {
        if (verboseEnabled) {
            record(LEVEL_I, tag, message, tr)
            sink(LEVEL_I, tag, message, tr)
        }
    }

    /** Peringatan — kegagalan nyata tanpa data sensitif; menyala di semua build. */
    fun w(tag: String, message: String, tr: Throwable? = null) {
        record(LEVEL_W, tag, message, tr)
        sink(LEVEL_W, tag, message, if (errorDetailsEnabled) tr else null)
    }

    /** Galat — kegagalan serius tanpa data sensitif; menyala di semua build. */
    fun e(tag: String, message: String, tr: Throwable? = null) {
        record(LEVEL_E, tag, message, tr)
        sink(LEVEL_E, tag, message, if (errorDetailsEnabled) tr else null)
    }
}
