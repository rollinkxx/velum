package com.rollinkxx.velum

import android.content.Context
import java.util.concurrent.ExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * State machine asynchronous untuk satu koneksi/reconnect.
 *
 * Setiap kandidat endpoint adalah state terpisah. Establish/restart dan RTT probe berjalan
 * pada worker; menunggu handshake berjalan pada VelumHandshakeWatcher dan tidak memblokir
 * worker. Tidak ada Thread.sleep(), Future.get(), atau CountDownLatch.await().
 */
class VelumAsyncConnection(
    private val worker: ExecutorService,
    private val watcher: VelumHandshakeWatcher
) {
    class Operation internal constructor(
        private val cancelled: AtomicBoolean,
        private val activeHandshake: AtomicReference<VelumHandshakeWatcher.Operation?>,
        private val cancelCompletion: () -> Unit
    ) {
        fun cancel() {
            if (cancelled.compareAndSet(false, true)) {
                activeHandshake.getAndSet(null)?.cancel()
                cancelCompletion()
            }
        }

        val isCancelled: Boolean get() = cancelled.get()
    }

    private enum class Stage { PRIMARY, PORT, HOST }

    fun connect(
        context: Context,
        prefs: Prefs,
        maxWaitMs: Long,
        externallyCancelled: () -> Boolean = { false },
        onComplete: (Boolean) -> Unit
    ): Operation = start(
        context = context,
        prefs = prefs,
        maxWaitMs = maxWaitMs,
        reconnect = false,
        externallyCancelled = externallyCancelled,
        onComplete = onComplete
    )

    fun reconnect(
        context: Context,
        prefs: Prefs,
        maxWaitMs: Long,
        externallyCancelled: () -> Boolean = { false },
        onComplete: (Boolean) -> Unit
    ): Operation = start(
        context = context,
        prefs = prefs,
        maxWaitMs = maxWaitMs,
        reconnect = true,
        externallyCancelled = externallyCancelled,
        onComplete = onComplete
    )

    private fun start(
        context: Context,
        prefs: Prefs,
        maxWaitMs: Long,
        reconnect: Boolean,
        externallyCancelled: () -> Boolean,
        onComplete: (Boolean) -> Unit
    ): Operation {
        val cancelled = AtomicBoolean(false)
        val completed = AtomicBoolean(false)
        val activeHandshake = AtomicReference<VelumHandshakeWatcher.Operation?>(null)

        fun finish(success: Boolean) {
            if (!completed.compareAndSet(false, true)) return
            activeHandshake.getAndSet(null)?.cancel()
            onComplete(success)
        }

        val operation = Operation(cancelled, activeHandshake) {
            finish(false)
        }

        val attemptedEndpoint = prefs.effectiveEndpoint
        val portCandidates = VelumEndpointFallback.portCandidates(attemptedEndpoint, prefs)
        var hostCandidates: List<String>? = null
        var portIndex = 0
        var hostIndex = 0

        fun isCancelled(): Boolean =
            cancelled.get() || externallyCancelled() || completed.get()

        fun submit(block: () -> Unit) {
            // Cancellation may race between the caller's check and this method.
            // Never silently drop the terminal transition: every operation must complete.
            if (isCancelled()) {
                finish(false)
                return
            }
            try {
                worker.execute {
                    if (isCancelled()) {
                        finish(false)
                    } else {
                        block()
                    }
                }
            } catch (_: RejectedExecutionException) {
                finish(false)
            }
        }

        fun nextHostCandidates() {
            if (hostCandidates == null && !isCancelled()) {
                hostCandidates = runCatching {
                    VelumEndpointFallback.rankedEndpointCandidates(prefs)
                }.getOrDefault(emptyList())
            }
        }

        lateinit var attempt: (Stage, String?) -> Unit

        fun nextFallback() {
            if (isCancelled()) {
                finish(false)
                return
            }
            if (portIndex < portCandidates.size) {
                val endpoint = portCandidates[portIndex++]
                attempt(Stage.PORT, endpoint)
                return
            }
            nextHostCandidates()
            val hosts = hostCandidates.orEmpty()
            if (hostIndex < hosts.size) {
                val host = hosts[hostIndex++]
                attempt(Stage.HOST, host)
                return
            }
            finish(false)
        }

        fun watch(stage: Stage, candidate: String?, baseline: Long) {
            if (isCancelled()) {
                finish(false)
                return
            }
            val callbackInvoked = AtomicBoolean(false)
            val handle = watcher.await(
                context = context,
                maxWaitMs = maxWaitMs,
                baselineHandshakeMs = baseline,
                externallyCancelled = ::isCancelled
            ) { success ->
                callbackInvoked.set(true)
                activeHandshake.getAndSet(null)
                if (isCancelled()) {
                    // Jangan lewatkan jalur terminal melalui submit(): submit sengaja
                    // menolak pekerjaan baru setelah generation stale/cancelled. Bila
                    // callback watcher datang tepat pada race ini, operasi tetap harus
                    // ditutup agar claim recovery tidak menggantung.
                    finish(false)
                } else {
                    submit {
                        if (isCancelled()) {
                            finish(false)
                        } else if (success) {
                            if (stage != Stage.PRIMARY) {
                                EndpointProbe.promotePendingCandidate(prefs)
                                VelumEndpointFallback.rememberWorkingEndpoint(prefs)
                            }
                            finish(true)
                        } else {
                            if (stage != Stage.PRIMARY) {
                                EndpointProbe.discardPendingCandidate(prefs)
                                if (!isCancelled()) prefs.workingEndpoint = null
                            }
                            nextFallback()
                        }
                    }
                }
            }
            // await() may invoke its callback before returning, or cancellation may race
            // with handle attachment. Publish first, then re-check both terminal signals.
            activeHandshake.set(handle)
            if (callbackInvoked.get() || isCancelled()) {
                activeHandshake.compareAndSet(handle, null)
                handle.cancel()
                if (isCancelled()) finish(false)
            }
        }

        attempt = { stage, candidate ->
            submit {
                if (isCancelled()) {
                    finish(false)
                    return@submit
                }
                try {
                    val baseline = VelumConnectionContract.handshakeBaseline(
                        latestHandshakeMs = VelumTunnel.traffic(context)?.latestHandshakeMs,
                        nowEpochMs = System.currentTimeMillis()
                    )
                    when (stage) {
                        Stage.PRIMARY -> {
                            if (reconnect) {
                                VelumTunnel.restart(context, prefs, shouldContinue = { !isCancelled() })
                            } else {
                                VelumTunnel.up(context, prefs)
                            }
                        }
                        Stage.PORT -> {
                            val endpoint = requireNotNull(candidate)
                            val host = endpoint.substringBeforeLast(':')
                            val port = endpoint.substringAfterLast(':').toIntOrNull()
                            if (port == null || !EndpointProbe.applyPortCandidate(prefs, host, port)) {
                                nextFallback()
                                return@submit
                            }
                            VelumTunnel.restart(context, prefs, shouldContinue = { !isCancelled() })
                        }
                        Stage.HOST -> {
                            val host = requireNotNull(candidate)
                            val failingHost = prefs.effectiveEndpoint?.let(VelumFormat::hostPart)
                            if (!EndpointProbe.applyCandidate(prefs, host, failingHost)) {
                                nextFallback()
                                return@submit
                            }
                            VelumTunnel.restart(context, prefs, shouldContinue = { !isCancelled() })
                        }
                    }
                    watch(stage, candidate, baseline)
                } catch (e: Exception) {
                    VelumLog.w("Velum", "kandidat koneksi gagal: $stage", e)
                    if (stage != Stage.PRIMARY) {
                        EndpointProbe.discardPendingCandidate(prefs)
                        if (!isCancelled()) prefs.workingEndpoint = null
                    }
                    nextFallback()
                }
            }
        }

        attempt(Stage.PRIMARY, null)
        return operation
    }
}
