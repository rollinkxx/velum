package com.rollinkxx.velum

import android.content.Context
import android.os.SystemClock
import java.util.concurrent.RejectedExecutionException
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
            // A completed watcher has already committed to its callback. A late cancel
            // must not suppress completion by changing the cancelled flag afterward.
            if (!completed.compareAndSet(false, true)) return
            cancelled.set(true)
            future.getAndSet(null)?.cancel(false)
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
            future.getAndSet(null)?.cancel(false)
            onComplete(result)
        }

        lateinit var check: () -> Unit

        // Prevent an immediate scheduled task from recursively scheduling its successor
        // before the previous ScheduledFuture has been published to `future`.
        val scheduleLock = Any()

        fun scheduleNext(delayMs: Long) {
            synchronized(scheduleLock) {
                if (completed.get() || cancelled.get()) return
                val scheduled = try {
                    scheduler.schedule(
                        { check() },
                        delayMs,
                        TimeUnit.MILLISECONDS
                    )
                } catch (_: RejectedExecutionException) {
                    // Executor teardown can race a reschedule. Resolve the operation instead
                    // of leaving its owner waiting for a callback that cannot arrive.
                    finish(false)
                    return
                }
                val previous = future.getAndSet(scheduled)
                if (completed.get() || cancelled.get()) {
                    if (future.compareAndSet(scheduled, null)) scheduled.cancel(false)
                } else {
                    previous?.cancel(false)
                }
            }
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
            if (handshakeMs != null && handshakeMs > baselineHandshakeMs) {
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

        fun production(): VelumHandshakeWatcher = VelumHandshakeWatcher(
            scheduler = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { runnable ->
                Thread(runnable, "velum-handshake").apply { isDaemon = true }
            }
        )
    }
}
