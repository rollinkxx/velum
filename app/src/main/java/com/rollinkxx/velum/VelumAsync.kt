package com.rollinkxx.velum

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Coordinator sambungan berskala proses untuk pemanggil yang siklus hidupnya lebih
 * pendek daripada sambungan itu sendiri (Activity/controller, ubin pengaturan cepat,
 * receiver boot).
 *
 * Sambungan bisa berlangsung belasan detik (handshake + fallback port/host). Bila
 * worker-nya milik komponen UI, `shutdown()` komponen itu membuat langkah berikutnya
 * ditolak (`RejectedExecutionException`), operasi berakhir `false`, dan pemanggil
 * menurunkan tunnel yang sebenarnya hampir tersambung. Pembatalan yang sah hanya
 * berasal dari niat pengguna yang lebih baru (`externallyCancelled`).
 *
 * Satu thread daemon cukup: langkah-langkah coordinator singkat (up/restart tunnel),
 * sedangkan penantian handshake berjalan di scheduler [VelumHandshakeWatcher].
 * Urutan serial antarpemanggil juga mencegah dua `up()`/`restart()` bertumpuk.
 */
internal object VelumAsync {
    val worker: ExecutorService by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "velum-async").apply { isDaemon = true }
        }
    }

    fun connection(): VelumAsyncConnection =
        VelumAsyncConnection(worker, VelumHandshakeWatcher.production())
}
