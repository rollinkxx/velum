package com.rollinkxx.velum

import android.content.Context
import com.wireguard.android.backend.Tunnel
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** One concrete step in a connection attempt. */
data class VelumConnectionAttempt(val id: String, val handshakeWaitMs: Long)

/** Side effects for a connection sequence; production implementation is kept off main. */
interface VelumAsyncConnectionPlan {
    fun firstAttempt(): VelumConnectionAttempt
    /** Prepare and return the next attempt after [failed], or null when exhausted. */
    fun nextAttempt(failed: VelumConnectionAttempt): VelumConnectionAttempt?
    /** Build/rebuild tunnel and return the new-session handshake baseline. */
    fun establish(attempt: VelumConnectionAttempt, cancelled: () -> Boolean): Long
    fun tunnelIsUp(): Boolean
    fun latestHandshakeMs(): Long?
    fun onAttemptSucceeded(attempt: VelumConnectionAttempt)
    fun onAttemptFailed(attempt: VelumConnectionAttempt)
    fun cleanupAfterFailure(cancelled: () -> Boolean)
}

/**
 * Asynchronous coordinator for a complete connection attempt.
 *
 * Blocking operations (`up/restart`, endpoint probes, and candidate selection) run on the
 * supplied worker. Handshake observation is scheduled by [VelumHandshakeWatcher], not by
 * sleeping on that worker. The caller's cancellation predicate is checked at every stage;
 * completion is delivered exactly once on the worker thread.
 */
class VelumAsyncConnection(
    private val worker: Executor,
    private val watcher: VelumHandshakeWatcher,
    private val plan: VelumAsyncConnectionPlan
) {
    class Operation internal constructor(private val cancelAction: () -> Unit) {
        fun cancel() = cancelAction()
    }

    fun connect(
        maxWaitMs: Long,
        cancelled: () -> Boolean = { false },
        onComplete: (Boolean) -> Unit
    ): Operation {
        val terminal = AtomicBoolean(false)
        val cancellation = AtomicBoolean(false)
        val activeWatch = AtomicReference<VelumHandshakeWatcher.Operation?>(null)

        fun isCancelled() = cancellation.get() || cancelled() || terminal.get()

        fun finish(result: Boolean) {
            if (!terminal.compareAndSet(false, true)) return
            activeWatch.getAndSet(null)?.cancel()
            try {
                worker.execute {
                    if (!result && !cancellation.get()) {
                        runCatching { plan.cleanupAfterFailure(cancelled) }
                    }
                    if (!cancellation.get()) onComplete(result && !cancelled())
                }
            } catch (_: RejectedExecutionException) {
                // Executor lifecycle may end while an operation is outstanding. No UI work
                // is performed here; dropping the callback is safer than invoking it on an
                // arbitrary backend/scheduler thread after its owner was destroyed.
            }
        }

        lateinit var attempt: (VelumConnectionAttempt) -> Unit

        fun advanceAfterFailure(failed: VelumConnectionAttempt) {
            if (isCancelled()) {
                finish(false)
                return
            }
            val next = runCatching { plan.nextAttempt(failed) }.getOrNull()
            if (next == null) finish(false) else attempt(next)
        }

        attempt = { current ->
            if (isCancelled()) {
                finish(false)
            } else {
                try {
                    worker.execute {
                        if (isCancelled()) {
                            finish(false)
                            return@execute
                        }
                        val baseline = try {
                            plan.establish(current, ::isCancelled)
                        } catch (e: Exception) {
                            VelumLog.w("Velum", "tahap koneksi gagal: ${current.id}", e)
                            plan.onAttemptFailed(current)
                            advanceAfterFailure(current)
                            return@execute
                        }
                        if (isCancelled()) {
                            finish(false)
                            return@execute
                        }
                        val watch = watcher.await(
                            maxWaitMs = current.handshakeWaitMs,
                            baselineHandshakeMs = baseline,
                            tunnelIsUp = plan::tunnelIsUp,
                            latestHandshakeMs = plan::latestHandshakeMs,
                            cancelled = ::isCancelled
                        ) { ready ->
                            try {
                                worker.execute {
                                    if (isCancelled()) {
                                        finish(false)
                                    } else if (ready && plan.tunnelIsUp()) {
                                        plan.onAttemptSucceeded(current)
                                        finish(true)
                                    } else {
                                        plan.onAttemptFailed(current)
                                        advanceAfterFailure(current)
                                    }
                                }
                            } catch (_: RejectedExecutionException) {
                                finish(false)
                            }
                        }
                        activeWatch.set(watch)
                        if (isCancelled()) activeWatch.getAndSet(null)?.cancel()
                    }
                } catch (_: RejectedExecutionException) {
                    finish(false)
                }
            }
        }

        val operation = Operation {
            cancellation.set(true)
            activeWatch.getAndSet(null)?.cancel()
        }
        if (maxWaitMs < 0L) {
            finish(false)
        } else {
            val first = runCatching { plan.firstAttempt() }.getOrNull()
            if (first == null) finish(false) else attempt(first)
        }
        return operation
    }

    companion object {
        /** Persists across Activity/controller recreation; handshake polling never owns a thread. */
        private val productionWorker: Executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, "velum-connection").apply { isDaemon = true }
        }

        /** Build a plan that preserves the exact fallback policy of source tag v0.1.1. */
        fun production(
            context: Context,
            prefs: Prefs,
            worker: Executor = productionWorker
        ): VelumAsyncConnection {
            val app = context.applicationContext
            val primaryEndpoint = prefs.effectiveEndpoint
            val portHost = primaryEndpoint?.let(VelumFormat::hostPart)
                ?: prefs.endpoint?.let(VelumFormat::hostPart)
            val ports = if (prefs.manualEndpoint.isNullOrBlank() && !portHost.isNullOrBlank()) {
                VelumPortFallback.candidates(portHost).take(MAX_PORT_FALLBACKS)
            } else emptyList()

            return VelumAsyncConnection(worker, VelumHandshakeWatcher.production(), object : VelumAsyncConnectionPlan {
                private var nextPort = 0
                private var hosts: List<String>? = null
                private var nextHost = 0
                private val failingHost = primaryEndpoint?.let(VelumFormat::hostPart)

                override fun firstAttempt() = VelumConnectionAttempt("PRIMARY", VelumConnectionContract.HANDSHAKE_WAIT_MS)

                override fun nextAttempt(failed: VelumConnectionAttempt): VelumConnectionAttempt? {
                    if (!prefs.manualEndpoint.isNullOrBlank()) return null
                    if (nextPort < ports.size) {
                        val endpoint = ports[nextPort++]
                        return VelumConnectionAttempt("PORT:$endpoint", VERIFIED_HANDSHAKE_WAIT_MS)
                    }
                    if (hosts == null) {
                        hosts = EndpointProbe.measureRanked(prefs)
                            .filter { it != failingHost }
                            .distinct()
                            .take(MAX_ENDPOINT_FALLBACKS)
                    }
                    val host = hosts.orEmpty().getOrNull(nextHost++) ?: return null
                    return VelumConnectionAttempt("HOST:$host", VERIFIED_HANDSHAKE_WAIT_MS)
                }

                override fun establish(attempt: VelumConnectionAttempt, cancelled: () -> Boolean): Long {
                    if (cancelled()) throw InterruptedException("niat sambung berubah")
                    val baseline = VelumConnectionContract.handshakeBaseline(
                        VelumTunnel.traffic(app)?.latestHandshakeMs,
                        System.currentTimeMillis()
                    )
                    when {
                        attempt.id == "PRIMARY" -> VelumTunnel.up(app, prefs)
                        attempt.id.startsWith("PORT:") -> {
                            val endpoint = attempt.id.substringAfter("PORT:")
                            val port = endpoint.substringAfterLast(':').toIntOrNull()
                                ?: throw IllegalArgumentException("port fallback tidak sah")
                            if (portHost.isNullOrBlank() || !EndpointProbe.applyPortCandidate(prefs, portHost, port)) {
                                throw IllegalStateException("kandidat port tidak dapat dipasang")
                            }
                            VelumTunnel.restart(app, prefs, shouldContinue = { !cancelled() })
                        }
                        attempt.id.startsWith("HOST:") -> {
                            val host = attempt.id.substringAfter("HOST:")
                            if (!EndpointProbe.applyCandidate(prefs, host, failingHost)) {
                                throw IllegalStateException("kandidat host tidak memindahkan endpoint")
                            }
                            VelumTunnel.restart(app, prefs, shouldContinue = { !cancelled() })
                        }
                        else -> throw IllegalArgumentException("tahap koneksi tidak dikenal")
                    }
                    return baseline
                }

                override fun tunnelIsUp() = VelumTunnel.state == Tunnel.State.UP
                override fun latestHandshakeMs() = VelumTunnel.traffic(app)?.latestHandshakeMs

                override fun onAttemptSucceeded(attempt: VelumConnectionAttempt) {
                    if (attempt.id != "PRIMARY") EndpointProbe.promotePendingCandidate(prefs)
                }

                override fun onAttemptFailed(attempt: VelumConnectionAttempt) {
                    if (attempt.id != "PRIMARY") EndpointProbe.discardPendingCandidate(prefs)
                }

                override fun cleanupAfterFailure(cancelled: () -> Boolean) {
                    if (VelumIntentPolicy.shouldDownAfterFailedConnect(cancelled(), VelumTunnel.desiredUp)) {
                        runCatching { VelumTunnel.down(app) }
                    }
                }
            })
        }

        private const val MAX_PORT_FALLBACKS = 3
        private const val MAX_ENDPOINT_FALLBACKS = 3
        private const val VERIFIED_HANDSHAKE_WAIT_MS = 3_000L
    }
}
