package com.rollinkxx.velum

import android.content.Context
import android.os.SystemClock
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Schedulable one-shot task; cancellation must be idempotent. */
fun interface VelumScheduledTask {
    fun cancel()
}

/** Small seam that makes handshake timing deterministic in JVM tests. */
fun interface VelumHandshakeScheduler {
    fun schedule(delayMs: Long, task: () -> Unit): VelumScheduledTask
}

/**
 * Observes a new WireGuard handshake without occupying a worker in a polling/sleep loop.
 * Every poll is a one-shot scheduled operation. Completion runs on the scheduler's thread;
 * callers must post UI work to the main looper themselves.
 */
class VelumHandshakeWatcher(
    private val scheduler: VelumHandshakeScheduler,
    private val nowElapsedMs: () -> Long,
    private val pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS
) {
    init {
        require(pollIntervalMs > 0L) { "pollIntervalMs harus positif" }
    }

    class Operation internal constructor(private val cancelAction: () -> Unit) {
        fun cancel() = cancelAction()
    }

    fun await(
        maxWaitMs: Long,
        baselineHandshakeMs: Long,
        tunnelIsUp: () -> Boolean,
        latestHandshakeMs: () -> Long?,
        cancelled: () -> Boolean = { false },
        onComplete: (Boolean) -> Unit
    ): Operation {
        require(maxWaitMs >= 0L) { "maxWaitMs tidak boleh negatif" }
        val terminal = AtomicBoolean(false)
        val cancelledFlag = AtomicBoolean(false)
        val currentTask = java.util.concurrent.atomic.AtomicReference<VelumScheduledTask?>(null)
        val deadline = nowElapsedMs() + maxWaitMs

        lateinit var poll: () -> Unit

        fun finish(result: Boolean) {
            if (!terminal.compareAndSet(false, true)) return
            currentTask.getAndSet(null)?.cancel()
            if (!cancelledFlag.get()) onComplete(result)
        }

        fun scheduleNext(delayMs: Long) {
            if (terminal.get() || cancelledFlag.get()) return
            val task = scheduler.schedule(delayMs) { poll() }
            currentTask.set(task)
            if (terminal.get() || cancelledFlag.get()) currentTask.getAndSet(null)?.cancel()
        }

        poll = poll@{
            if (terminal.get() || cancelledFlag.get()) return@poll
            if (cancelled()) {
                finish(false)
            } else if (!tunnelIsUp()) {
                finish(false)
            } else {
                val latest = runCatching(latestHandshakeMs).getOrNull()
                if (latest != null && VelumConnectionContract.isFreshHandshake(latest, baselineHandshakeMs)) {
                    finish(true)
                } else {
                    val remaining = deadline - nowElapsedMs()
                    if (remaining <= 0L) finish(false)
                    else scheduleNext(minOf(pollIntervalMs, remaining).coerceAtLeast(1L))
                }
            }
        }

        val operation = Operation {
            cancelledFlag.set(true)
            terminal.set(true)
            currentTask.getAndSet(null)?.cancel()
        }
        scheduleNext(0L)
        return operation
    }

    companion object {
        const val DEFAULT_POLL_INTERVAL_MS = 250L

        private val productionExecutor: ScheduledExecutorService by lazy {
            Executors.newSingleThreadScheduledExecutor { runnable ->
                Thread(runnable, "velum-handshake").apply { isDaemon = true }
            }
        }

        fun production(): VelumHandshakeWatcher = VelumHandshakeWatcher(
            scheduler = VelumHandshakeScheduler { delayMs, task ->
                val future = productionExecutor.schedule(task, delayMs, TimeUnit.MILLISECONDS)
                VelumScheduledTask { future.cancel(false) }
            },
            nowElapsedMs = SystemClock::elapsedRealtime
        )

        fun forTunnel(context: Context): Pair<() -> Boolean, () -> Long?> {
            val app = context.applicationContext
            return Pair(
                { VelumTunnel.state == com.wireguard.android.backend.Tunnel.State.UP },
                { VelumTunnel.traffic(app)?.latestHandshakeMs }
            )
        }
    }
}
