package com.rollinkxx.velum

import android.content.Context
import android.os.SystemClock
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Menunggu handshake baru tanpa memblokir worker recovery.
 *
 * Backend WireGuard yang dipakai Velum tidak mengekspos callback perubahan handshake.
 * Karena itu watcher tetap melakukan probe terjadwal, tetapi setiap probe adalah one-shot
 * event yang dapat dibatalkan; tidak ada Thread.sleep() atau loop blocking.
 */
class VelumHandshakeWatcher(
    private val scheduler: ScheduledExecutorService,
    private val nowMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val nowEpochMs: () -> Long = { System.currentTimeMillis() },
    private val pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS
) {
    init {
        require(pollIntervalMs > 0) { "pollIntervalMs harus positif" }
    }

    fun interface HandshakeProbe {
        fun latestHandshakeMs(): Long?
    }

    class Operation internal constructor(
        private val cancelled: AtomicBoolean,
        private val completed: AtomicBoolean,
        private val future: AtomicReference<ScheduledFuture<*>?>
    ) {
        /** Membatalkan watcher secara diam-diam; callback hasil tidak dipanggil. */
        fun cancel() {
            // completed lebih dulu: finish() yang sedang berjalan tidak boleh memanggil callback.
            completed.set(true)
            cancelled.set(true)
            future.get()?.cancel(false)
        }

        val isCancelled: Boolean
            get() = cancelled.get()
    }

    /** Adapter production untuk statistik handshake WireGuard. */
    fun await(
        context: Context,
        maxWaitMs: Long,
        baselineHandshakeMs: Long,
        externallyCancelled: () -> Boolean = { false },
        onComplete: (Boolean) -> Unit
    ): Operation = await(
        maxWaitMs = maxWaitMs,
        baselineHandshakeMs = baselineHandshakeMs,
        probe = HandshakeProbe {
            VelumTunnel.traffic(context)?.latestHandshakeMs
        },
        externallyCancelled = externallyCancelled,
        onComplete = onComplete
    )

    /** API pure-JVM yang dipakai unit test dan dapat dipakai adapter lain. */
    fun await(
        maxWaitMs: Long,
        baselineHandshakeMs: Long,
        probe: HandshakeProbe,
        externallyCancelled: () -> Boolean = { false },
        onComplete: (Boolean) -> Unit
    ): Operation {
        require(maxWaitMs >= 0) { "maxWaitMs tidak boleh negatif" }

        val cancelled = AtomicBoolean(false)
        val completed = AtomicBoolean(false)
        val future = AtomicReference<ScheduledFuture<*>?>(null)
        val operation = Operation(cancelled, completed, future)
        val startedAt = nowMs()
        val deadline = startedAt + maxWaitMs

        fun finish(result: Boolean) {
            if (!completed.compareAndSet(false, true)) return
            if (cancelled.get()) return
            future.get()?.cancel(false)
            onComplete(result)
        }

        lateinit var check: () -> Unit

        fun scheduleNext(delayMs: Long) {
            if (completed.get() || cancelled.get()) return
            val scheduled = scheduler.schedule(
                { check() },
                delayMs,
                TimeUnit.MILLISECONDS
            )
            future.set(scheduled)
            if (completed.get() || cancelled.get()) scheduled.cancel(false)
        }

        check = check@{
            if (completed.get() || cancelled.get()) return@check

            if (externallyCancelled()) {
                finish(false)
                return@check
            }

            val now = nowMs()
            if (now >= deadline) {
                finish(false)
                return@check
            }

            val handshakeMs = runCatching { probe.latestHandshakeMs() }.getOrNull()
            if (handshakeMs != null &&
                VelumConnectionContract.isFreshHandshake(handshakeMs, baselineHandshakeMs, nowEpochMs())
            ) {
                finish(true)
                return@check
            }

            val remainingMs = deadline - now
            scheduleNext(minOf(pollIntervalMs, remainingMs).coerceAtLeast(1L))
        }

        scheduleNext(0L)
        return operation
    }

    companion object {
        const val DEFAULT_POLL_INTERVAL_MS = 250L

        /**
         * Satu watcher (dan satu thread scheduler) per proses. State tiap penantian hidup
         * di [Operation], bukan di instance, jadi berbagi aman. Dulu setiap pemanggilan
         * membuat scheduler baru yang tidak pernah di-shutdown: satu thread bocor per
         * sambung/ubin/boot/siklus monitor.
         */
        private val shared: VelumHandshakeWatcher by lazy {
            VelumHandshakeWatcher(
                scheduler = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { runnable ->
                    Thread(runnable, "velum-handshake").apply { isDaemon = true }
                }
            )
        }

        fun production(): VelumHandshakeWatcher = shared
    }
}
