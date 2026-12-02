package com.rollinkxx.velum

import android.content.Context
import android.os.SystemClock
import com.wireguard.android.backend.Tunnel

/** Satu jalur bukti untuk semua pelaku koneksi: State.UP saja tidak cukup. */
object VelumConnectionContract {
    const val HANDSHAKE_WAIT_MS = 8_000L
    const val HANDSHAKE_POLL_MS = 250L

    fun accepted(tunnelUp: Boolean, handshakeReady: Boolean, intentStale: Boolean): Boolean =
        tunnelUp && handshakeReady && !intentStale

    /**
     * Satu primitive pembangunan koneksi untuk UI, tile, boot, dan recovery.
     *
     * Fallback endpoint berada di dalam primitive ini, bukan di pemanggil. Dengan
     * begitu semua pelaku otomatis mendapat port fallback dan rotasi kandidat yang
     * sama; sebelumnya hanya [VelumController.connect] yang menjalankannya.
     */
    fun connect(
        context: Context,
        prefs: Prefs,
        maxWaitMs: Long = HANDSHAKE_WAIT_MS,
        cancelled: () -> Boolean = { false }
    ): Boolean {
        val attemptedEndpoint = prefs.effectiveEndpoint
        val connected = connectWithFallback(
            cancelled = cancelled,
            primary = {
                establishAndVerify(context, prefs, maxWaitMs, cancelled) {
                    VelumTunnel.up(context, prefs)
                }
            },
            portFallback = {
                EndpointProbe.invalidateFailedEndpoint(prefs, attemptedEndpoint)
                VelumEndpointFallback.tryPortFallback(context, prefs, attemptedEndpoint, cancelled)
            },
            endpointFallback = {
                VelumEndpointFallback.tryValidatedEndpointFallback(context, prefs, cancelled)
            }
        )
        if (connected) VelumEndpointFallback.rememberWorkingEndpoint(prefs)
        return connected
    }

    /**
     * Urutan fallback yang dapat diuji tanpa Android: koneksi utama, lalu port resmi,
     * lalu kandidat host lain. Setiap tahap berhenti bila niat pengguna sudah berubah.
     */
    internal fun connectWithFallback(
        cancelled: () -> Boolean,
        primary: () -> Boolean,
        portFallback: () -> Boolean,
        endpointFallback: () -> Boolean
    ): Boolean {
        if (primary()) return true
        if (cancelled()) return false
        if (portFallback()) return true
        if (cancelled()) return false
        return endpointFallback()
    }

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

    /** Blocking; panggil hanya dari thread latar. */
    fun awaitHandshake(
        context: Context,
        maxWaitMs: Long,
        baselineHandshakeMs: Long = 0L,
        cancelled: () -> Boolean = { false }
    ): Boolean {
        val deadline = SystemClock.elapsedRealtime() + maxWaitMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (cancelled()) return false
            if (VelumTunnel.state != Tunnel.State.UP) return false
            if (isFreshHandshake(
                    VelumTunnel.traffic(context)?.latestHandshakeMs ?: 0L,
                    baselineHandshakeMs
                )
            ) return true
            try {
                Thread.sleep(HANDSHAKE_POLL_MS)
            } catch (_: InterruptedException) {
                return false
            }
        }
        return false
    }

    /** Timestamp lama tidak boleh mengesahkan endpoint/sesi yang baru dibangun. */
    fun isFreshHandshake(latestHandshakeMs: Long, baselineHandshakeMs: Long): Boolean =
        latestHandshakeMs > 0L && latestHandshakeMs > baselineHandshakeMs

    /** Baseline sesi baru; menutup celah ketika statistik lama masih terlihat setelah restart. */
    fun handshakeBaseline(latestHandshakeMs: Long?, nowEpochMs: Long): Long =
        maxOf(latestHandshakeMs ?: 0L, nowEpochMs)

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
