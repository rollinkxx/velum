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

    private enum class Stage { PRIMARY, PORT, HOST, HOST_PORT }

    private companion object {
        const val PRIMARY_HANDSHAKE_WAIT_MS = 12_000L
    }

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
        // Endpoint sisa versi lama bisa menunjuk alamat non-ingress; bersihkan sebelum
        // percobaan pertama agar tidak menghabiskan seluruh anggaran handshake.
        EndpointProbe.sanitizeStoredEndpoints(prefs)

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

        var hostCandidates: List<String>? = null
        var hostIndex = 0
        var portIndex = 0
        val primaryHost = prefs.effectiveEndpoint?.let(VelumFormat::hostPart)

        fun isCancelled(): Boolean =
            cancelled.get() || externallyCancelled() || completed.get()

        fun submit(block: () -> Unit) {
            // Operasi yang dibatalkan tetap WAJIB menutup dirinya: pemanggil (receiver
            // boot, klaim recovery ReconnectMonitor, status busy controller) menunggu
            // onComplete. finish() idempoten, jadi aman dipanggil di sini.
            if (isCancelled()) {
                finish(false)
                return
            }
            try {
                worker.execute(block)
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
            nextHostCandidates()
            val hosts = hostCandidates.orEmpty()
            if (hostIndex < hosts.size) {
                val host = hosts[hostIndex++]
                portIndex = 0
                attempt(Stage.HOST, host)
                return
            }
            finish(false)
        }

        /** Coba port fallback resmi untuk host yang sama sebelum berpindah host. */
        fun nextPort(host: String) {
            if (isCancelled()) {
                finish(false)
                return
            }
            if (!prefs.manualEndpoint.isNullOrBlank()) {
                nextFallback()
                return
            }
            val ports = VelumUpstream.WG_FALLBACK_PORTS
            while (portIndex < ports.size) {
                val port = ports[portIndex++]
                val endpoint = VelumPortFallback.endpointFor(host, port) ?: continue
                val stage = if (host == primaryHost) Stage.PORT else Stage.HOST_PORT
                attempt(stage, endpoint)
                return
            }
            portIndex = 0
            nextFallback()
        }

        /** Setelah kandidat gagal, lanjutkan port lain pada host sama, lalu host lain. */
        fun afterFailure(stage: Stage, candidate: String?) {
            if (stage != Stage.PRIMARY) EndpointProbe.discardPendingCandidate(prefs)
            when (stage) {
                Stage.PRIMARY -> primaryHost?.let(::nextPort) ?: nextFallback()
                Stage.PORT -> candidate?.let { nextPort(VelumFormat.hostPart(it)) } ?: nextFallback()
                Stage.HOST -> {
                    portIndex = 0
                    candidate?.let(::nextPort) ?: nextFallback()
                }
                Stage.HOST_PORT -> candidate?.let { nextPort(VelumFormat.hostPart(it)) } ?: nextFallback()
            }
        }

        fun watch(stage: Stage, candidate: String?, baseline: Long) {
            if (isCancelled()) {
                finish(false)
                return
            }
            // Do not let an unresponsive primary ingress consume the entire operation
            // budget: host failover must start promptly. Respect shorter caller budgets;
            // alternate ingress hosts keep their separately bounded verification window.
            val candidateWaitMs =
                if (stage == Stage.PRIMARY) minOf(maxWaitMs, PRIMARY_HANDSHAKE_WAIT_MS)
                else VelumEndpointFallback.VERIFIED_HANDSHAKE_WAIT_MS
            // watcher.await may invoke its callback before returning the handle. Track
            // that race so an already-finished handle is never installed over a newer
            // operation, and cancellation cannot miss a handle being installed.
            val callbackDelivered = AtomicBoolean(false)
            val handle = watcher.await(
                context = context,
                maxWaitMs = candidateWaitMs,
                baselineHandshakeMs = baseline,
                externallyCancelled = ::isCancelled
            ) { success ->
                callbackDelivered.set(true)
                activeHandshake.set(null)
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
                            }
                            // Semua jalur sukses mencatat endpoint yang terbukti handshake,
                            // bukan hanya fallback. Controller memanggil ini juga; idempoten.
                            VelumEndpointFallback.rememberWorkingEndpoint(prefs)
                            finish(true)
                        } else {
                            afterFailure(stage, candidate)
                        }
                    }
                }
            }

            if (!callbackDelivered.get()) {
                activeHandshake.set(handle)
                // Reconcile cancellation or callback delivery racing with installation.
                if (callbackDelivered.get()) {
                    activeHandshake.compareAndSet(handle, null)
                } else if (isCancelled() && activeHandshake.compareAndSet(handle, null)) {
                    handle.cancel()
                }
            } else if (isCancelled()) {
                // Callback completed before await returned; no active slot existed for
                // Operation.cancel() to observe, so close the returned handle here.
                handle.cancel()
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
                                VelumTunnel.up(context, prefs, shouldContinue = { !isCancelled() })
                            }
                        }
                        Stage.PORT, Stage.HOST_PORT -> {
                            val endpoint = requireNotNull(candidate)
                            val host = VelumFormat.hostPart(endpoint)
                            val port = endpoint.substringAfterLast(':').toIntOrNull()
                            if (port == null || !EndpointProbe.applyPortCandidate(prefs, host, port)) {
                                afterFailure(stage, candidate)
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
                    afterFailure(stage, candidate)
                }
            }
        }

        attempt(Stage.PRIMARY, null)
        return operation
    }
}
