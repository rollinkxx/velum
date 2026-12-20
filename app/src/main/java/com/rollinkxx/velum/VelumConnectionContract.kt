package com.rollinkxx.velum

import android.content.Context
import com.wireguard.android.backend.Tunnel
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Satu jalur bukti untuk semua pelaku koneksi: State.UP saja tidak cukup. */
object VelumConnectionContract {
    const val HANDSHAKE_WAIT_MS = 8_000L

    /**
     * Toleransi jam dinding untuk handshake yang datang setelah jam perangkat mundur.
     * Backend memberi timestamp epoch, bukan monotonic, jadi selisih kecil antara
     * timestamp handshake dan jam sekarang tetap harus diterima.
     */
    const val CLOCK_SKEW_TOLERANCE_MS = 5 * 60_000L

    private val handshakeWatcher by lazy { VelumHandshakeWatcher.production() }

    fun accepted(tunnelUp: Boolean, handshakeReady: Boolean, intentStale: Boolean): Boolean =
        tunnelUp && handshakeReady && !intentStale

    /** Satu primitive restart endpoint: transisi atomik lalu handshake wajib. */
    fun reconnect(
        context: Context,
        prefs: Prefs,
        maxWaitMs: Long,
        cancelled: () -> Boolean = { false }
    ): Boolean = establishAndVerify(context, prefs, maxWaitMs, cancelled) {
        VelumTunnel.restart(context, prefs, shouldContinue = { !cancelled() })
    }

    /**
     * Menjalankan transisi tunnel lalu memverifikasi handshake baru.
     *
     * Baseline handshake dan cleanup sengaja berada di satu tempat: `connect` dan
     * `reconnect` sebelumnya memiliki dua salinan yang mudah tidak sinkron ketika
     * aturan pembatalan atau teardown berubah.
     */
    private fun establishAndVerify(
        context: Context,
        prefs: Prefs,
        maxWaitMs: Long,
        cancelled: () -> Boolean,
        establish: () -> Unit
    ): Boolean {
        if (cancelled()) return false
        // Statistik backend bisa sementara null tepat setelah restart. Bila fallback ke 0L,
        // handshake lama yang masih dikembalikan pada polling berikutnya dapat mengesahkan
        // endpoint/sesi baru tanpa ada handshake baru. Waktu mulai sesi menjadi pagar kedua;
        // timestamp handshake yang sah harus lebih baru dari keduanya.
        val baseline = handshakeBaseline(
            latestHandshakeMs = VelumTunnel.traffic(context)?.latestHandshakeMs,
            nowEpochMs = System.currentTimeMillis()
        )
        establish()
        val valid = verify(context, maxWaitMs, baseline, cancelled)
        cleanupIfStillOwned(context, valid, cancelled)
        return valid
    }

    /** Memverifikasi tunnel yang sudah dibangun, termasuk handshake WireGuard. */
    fun verify(
        context: Context,
        maxWaitMs: Long,
        baselineHandshakeMs: Long = 0L,
        cancelled: () -> Boolean = { false }
    ): Boolean {
        val handshake = awaitHandshake(context, maxWaitMs, baselineHandshakeMs, cancelled)
        return accepted(
            tunnelUp = VelumTunnel.state == Tunnel.State.UP,
            handshakeReady = handshake,
            intentStale = cancelled()
        )
    }

    /**
     * Menunggu handshake secara asynchronous. Callback dipanggil paling banyak sekali.
     * Pemanggil harus menyimpan dan membatalkan [VelumHandshakeWatcher.Operation] ketika
     * lifecycle atau niat pemanggil berakhir.
     */
    fun awaitHandshakeAsync(
        context: Context,
        maxWaitMs: Long,
        baselineHandshakeMs: Long = 0L,
        cancelled: () -> Boolean = { false },
        onComplete: (Boolean) -> Unit
    ): VelumHandshakeWatcher.Operation = handshakeWatcher.await(
        context = context,
        maxWaitMs = maxWaitMs,
        baselineHandshakeMs = baselineHandshakeMs,
        externallyCancelled = { cancelled() || VelumTunnel.state != Tunnel.State.UP },
        onComplete = onComplete
    )

    /**
     * Compatibility bridge untuk entry point sinkron lama yang sudah berjalan di worker.
     * Penungguan handshake tetap dijadwalkan oleh watcher (bukan polling/sleep), tetapi
     * method ini sengaja menunggu callback agar API sinkron connect/reconnect tidak berubah.
     * Jalur UI/controller memakai [awaitHandshakeAsync] langsung.
     */
    fun awaitHandshake(
        context: Context,
        maxWaitMs: Long,
        baselineHandshakeMs: Long = 0L,
        cancelled: () -> Boolean = { false }
    ): Boolean {
        if (cancelled() || VelumTunnel.state != Tunnel.State.UP) return false
        val completed = CountDownLatch(1)
        var result = false
        val operation = awaitHandshakeAsync(
            context = context,
            maxWaitMs = maxWaitMs,
            baselineHandshakeMs = baselineHandshakeMs,
            cancelled = cancelled
        ) {
            result = it
            completed.countDown()
        }
        return try {
            completed.await(maxWaitMs + 250L, TimeUnit.MILLISECONDS) && result
        } catch (_: InterruptedException) {
            operation.cancel()
            false
        } finally {
            if (cancelled()) operation.cancel()
        }
    }

    /**
     * Timestamp lama tidak boleh mengesahkan endpoint/sesi yang baru dibangun.
     *
     * Jalur normal: handshake baru harus lebih besar dari baseline. Bila jam perangkat
     * mundur, handshake baru dapat memiliki epoch di bawah baseline lama; nilai itu
     * diterima hanya bila berbeda dari baseline dan masih dekat dengan jam sekarang
     * (toleransi [CLOCK_SKEW_TOLERANCE_MS]). Handshake basi yang sama dengan baseline
     * tetap ditolak.
     */
    fun isFreshHandshake(
        latestHandshakeMs: Long,
        baselineHandshakeMs: Long,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (latestHandshakeMs <= 0L) return false
        if (latestHandshakeMs > baselineHandshakeMs) return true
        return latestHandshakeMs != baselineHandshakeMs &&
            latestHandshakeMs >= nowEpochMs - CLOCK_SKEW_TOLERANCE_MS
    }

    /**
     * Baseline sesi baru.
     *
     * Timestamp handshake terakhir dari backend dipakai apa adanya; jam dinding hanya
     * menjadi cadangan ketika statistik backend belum tersedia. Sebelumnya nilai ini
     * memakai `max(latest, now)`, sehingga jam perangkat yang melompat ke depan membuat
     * baseline berada di masa depan dan handshake sah ditolak terus-menerus (F-12).
     * Lompatan jam ke belakang masih menjadi risiko residual yang sama seperti backend.
     */
    fun handshakeBaseline(latestHandshakeMs: Long?, nowEpochMs: Long): Long =
        latestHandshakeMs?.takeIf { it > 0L } ?: nowEpochMs

    private fun cleanupIfStillOwned(context: Context, valid: Boolean, cancelled: () -> Boolean) {
        if (valid) return
        // Operasi basi hanya boleh mematikan tunnel bila niat terbaru OFF. Bila niat
        // terbaru adalah sambung, teardown akan mematikan tunnel yang sedang dibangun
        // pemilik baru. Operasi yang tidak basi tetap membersihkan kegagalannya sendiri.
        if (VelumIntentPolicy.shouldDownAfterFailedConnect(cancelled(), VelumTunnel.desiredUp)) {
            runCatching { VelumTunnel.down(context) }
        }
    }
}
