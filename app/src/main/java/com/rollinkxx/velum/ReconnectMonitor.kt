package com.rollinkxx.velum

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.SystemClock
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Monitor lifecycle-level untuk reconnect VPN.
 *
 * Semua establish/restart dan probe endpoint berjalan pada worker. Penantian handshake
 * ditangani [VelumHandshakeWatcher], sedangkan backoff ditangani scheduler satu thread.
 * Dengan demikian worker tidak tertahan oleh sleep atau polling handshake selama beberapa
 * detik, tetapi claim dan generation intent tetap menjadi pagar correctness.
 *
 * Claim recovery memakai token kepemilikan: operasi yang lebih baru tidak dapat dilepas
 * oleh operasi lama (F-11).
 */
object ReconnectMonitor {
    private const val TAG = "Velum"
    private const val DEBOUNCE_MS = 3000L
    internal val BACKOFF_MS = longArrayOf(2000, 5000, 10000, 30000, 60000)

    @Volatile private var recoveryWorker: ExecutorService? = null
    @Volatile private var retryScheduler: ScheduledExecutorService? = null
    @Volatile private var asyncConnection: VelumAsyncConnection? = null
    @Volatile private var activeConnection: VelumAsyncConnection.Operation? = null
    @Volatile private var activeRetry: ScheduledFuture<*>? = null
    @Volatile private var callback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var lastBounceMs = 0L

    /** Claim atomik: hanya satu recovery state machine boleh aktif. */
    private val bouncing = VelumRecoveryClaim()

    @Synchronized
    private fun worker(): ExecutorService = recoveryWorker?.takeUnless { it.isShutdown }
        ?: Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "velum-recovery").apply { isDaemon = true }
        }.also { recoveryWorker = it }

    @Synchronized
    private fun retryScheduler(): ScheduledExecutorService =
        retryScheduler?.takeUnless { it.isShutdown }
            ?: Executors.newSingleThreadScheduledExecutor { runnable ->
                Thread(runnable, "velum-retry").apply { isDaemon = true }
            }.also { retryScheduler = it }

    @Synchronized
    private fun connection(): VelumAsyncConnection =
        asyncConnection ?: VelumAsyncConnection(
            worker = worker(),
            watcher = VelumHandshakeWatcher.production()
        ).also { asyncConnection = it }

    private fun submit(block: () -> Unit): Boolean = try {
        worker().execute(block)
        true
    } catch (_: RejectedExecutionException) {
        false
    }

    private fun releaseClaim(token: Long) {
        bouncing.release(token)
    }

    /** Apakah callback default-network sedang terdaftar. */
    val isActive: Boolean get() = callback != null

    /** Mendaftarkan monitor; idempotent dan aman dipanggil dari beberapa lifecycle entry point. */
    @Synchronized
    fun ensure(context: Context) {
        if (callback != null) return
        val app = context.applicationContext
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (!fromOwnTunnel(app, network)) scheduleBounce(app, "tersedia")
            }

            override fun onLost(network: Network) {
                if (!fromOwnTunnel(app, network)) scheduleBounce(app, "hilang")
            }
        }
        lastBounceMs = SystemClock.elapsedRealtime()
        try {
            cm.registerDefaultNetworkCallback(cb)
        } catch (e: Exception) {
            VelumLog.w(TAG, "gagal mendaftar network callback", e)
            return
        }
        callback = cb
        recoverIfNeeded(app, VelumRecoveryDecision.Trigger.BOOT_OR_UPDATE)
    }

    /**
     * Menghentikan monitor dan seluruh pekerjaan asynchronous.
     * Dipanggil saat disconnect manual, VpnService destruction/revoke, atau intent OFF.
     */
    fun stop(context: Context) {
        // Snapshot di dalam kunci, aksi di luar kunci. `Operation.cancel()` memanggil
        // callback secara sinkron dan callback itu bisa masuk kembali ke `VelumTunnel`;
        // memegang monitor ini saat cancel membentuk urutan RM→VT yang berlawanan
        // dengan VT→RM di `VelumTunnel.refreshState` (temuan `AUD-STAB-001`).
        val cb: ConnectivityManager.NetworkCallback?
        val koneksi: VelumAsyncConnection.Operation?
        val ulang: ScheduledFuture<*>?
        val pekerja: ExecutorService?
        val penjadwal: ScheduledExecutorService?
        val token: Long
        synchronized(this) {
            cb = callback
            callback = null
            koneksi = activeConnection
            activeConnection = null
            ulang = activeRetry
            activeRetry = null
            pekerja = recoveryWorker
            recoveryWorker = null
            penjadwal = retryScheduler
            retryScheduler = null
            asyncConnection = null
            token = bouncing.currentToken()
        }
        if (cb != null) {
            try {
                context.applicationContext
                    .getSystemService(ConnectivityManager::class.java)
                    ?.unregisterNetworkCallback(cb)
            } catch (e: Exception) {
                VelumLog.w(TAG, "gagal melepas network callback", e)
            }
        }
        koneksi?.cancel()
        ulang?.cancel(false)
        pekerja?.shutdownNow()
        penjadwal?.shutdownNow()
        // Hanya melepas claim yang terlihat saat snapshot; claim pemilik baru diabaikan.
        bouncing.release(token)
    }

    /** Menjadwalkan recovery untuk event lifecycle/tunnel-down. */
    fun recoverIfNeeded(context: Context, trigger: VelumRecoveryDecision.Trigger) {
        val app = context.applicationContext
        val token = bouncing.tryClaim()
        if (token == 0L) return
        lastBounceMs = SystemClock.elapsedRealtime()
        val gen = VelumTunnel.currentIntent
        if (!submit {
            try {
                val prefs = try {
                    Prefs.of(app)
                } catch (e: KeystoreUnavailableException) {
                    VelumLog.w(TAG, "recovery dibatalkan: penyimpanan aman tidak tersedia", e)
                    releaseClaim(token)
                    return@submit
                } catch (e: StorageException) {
                    VelumLog.w(TAG, "recovery dibatalkan: penyimpanan lokal bermasalah", e)
                    releaseClaim(token)
                    return@submit
                }
                VelumTunnel.refreshState(app)
                val should = VelumRecoveryDecision.shouldSchedule(
                    trigger = trigger,
                    wasUp = prefs.wasUp,
                    registered = prefs.isRegistered,
                    tunnelUp = VelumTunnel.state == com.wireguard.android.backend.Tunnel.State.UP,
                    bouncing = false,
                    intentStale = VelumTunnel.intentStale(gen)
                )
                if (!should) {
                    releaseClaim(token)
                    return@submit
                }
                if (VelumTunnel.state != com.wireguard.android.backend.Tunnel.State.UP) {
                    startAsyncConnect(app, prefs, gen, token)
                } else if (trigger == VelumRecoveryDecision.Trigger.NETWORK) {
                    startAsyncBounce(app, prefs, gen, token)
                } else {
                    releaseClaim(token)
                }
            } catch (e: Exception) {
                VelumLog.w(TAG, "recovery otomatis gagal", e)
                releaseClaim(token)
            }
        }) {
            releaseClaim(token)
        }
    }

    private fun fromOwnTunnel(app: Context, network: Network): Boolean = try {
        app.getSystemService(ConnectivityManager::class.java)
            ?.getNetworkCapabilities(network)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
    } catch (e: Exception) {
        VelumLog.d(TAG, "kapabilitas jaringan tidak terbaca", e)
        false
    }

    private fun scheduleBounce(app: Context, reason: String) {
        if (VelumTunnel.state != com.wireguard.android.backend.Tunnel.State.UP) {
            recoverIfNeeded(app, VelumRecoveryDecision.Trigger.NETWORK)
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastBounceMs < DEBOUNCE_MS) return
        val token = bouncing.tryClaim()
        if (token == 0L) return
        lastBounceMs = now
        val gen = VelumTunnel.currentIntent
        if (!submit {
            try {
                val prefs = try {
                    Prefs.of(app)
                } catch (e: KeystoreUnavailableException) {
                    VelumLog.w(TAG, "pantulan dibatalkan: penyimpanan aman tidak tersedia", e)
                    releaseClaim(token)
                    return@submit
                } catch (e: StorageException) {
                    VelumLog.w(TAG, "pantulan dibatalkan: penyimpanan lokal bermasalah", e)
                    releaseClaim(token)
                    return@submit
                }
                if (!prefs.wasUp || !prefs.isRegistered || VelumTunnel.intentStale(gen)) {
                    releaseClaim(token)
                    return@submit
                }
                if (VelumTunnel.state != com.wireguard.android.backend.Tunnel.State.UP) {
                    startAsyncConnect(app, prefs, gen, token)
                } else {
                    VelumLog.i(TAG, "jaringan $reason: memantul tunnel")
                    startAsyncBounce(app, prefs, gen, token)
                }
            } catch (e: Exception) {
                VelumLog.w(TAG, "pantulan jaringan gagal dimulai", e)
                releaseClaim(token)
            }
        }) {
            releaseClaim(token)
        }
    }

    private fun wasUpSafe(app: Context): Boolean = try {
        Prefs.of(app).wasUp
    } catch (_: KeystoreUnavailableException) {
        false
    } catch (_: StorageException) {
        false
    }

    /** EndpointProbe.refresh tetap blocking, tetapi hanya dijalankan pada recovery worker. */
    private fun startAsyncConnect(app: Context, prefs: Prefs, gen: Int, token: Long) {
        if (!wasUpSafe(app) || VelumTunnel.intentStale(gen) || VpnService.prepare(app) != null) {
            releaseClaim(token)
            return
        }
        EndpointProbe.refresh(prefs)
        if (VelumTunnel.intentStale(gen)) {
            releaseClaim(token)
            return
        }
        activeConnection = connection().connect(
            context = app,
            prefs = prefs,
            maxWaitMs = VelumConnectionContract.HANDSHAKE_WAIT_MS,
            externallyCancelled = { VelumTunnel.intentStale(gen) }
        ) { connected ->
            activeConnection = null
            if (connected && !VelumTunnel.intentStale(gen)) {
                lastBounceMs = SystemClock.elapsedRealtime()
                VelumLog.i(TAG, "sambung ulang latar berhasil")
            } else if (VelumIntentPolicy.shouldDownAfterFailedConnect(
                    VelumTunnel.intentStale(gen), VelumTunnel.desiredUp
                )
            ) {
                runCatching { VelumTunnel.down(app) }
            }
            if (!connected) VelumLog.w(TAG, "sambung ulang latar gagal: handshake tidak terbukti")
            releaseClaim(token)
        }
    }

    /** Down + retry terjadwal; tidak ada sleep pada worker. */
    private fun startAsyncBounce(app: Context, prefs: Prefs, gen: Int, token: Long) {
        if (VelumTunnel.intentStale(gen)) {
            releaseClaim(token)
            return
        }
        runCatching { VelumTunnel.down(app) }
            .onFailure {
                VelumLog.w(TAG, "gagal mematikan tunnel sebelum pantulan", it)
                releaseClaim(token)
            }
            .onSuccess { scheduleBounceAttempt(app, prefs, gen, 0, token) }
    }

    private fun scheduleBounceAttempt(
        app: Context,
        prefs: Prefs,
        gen: Int,
        index: Int,
        token: Long
    ) {
        if (index >= BACKOFF_MS.size || VelumTunnel.intentStale(gen) || !wasUpSafe(app)) {
            if (index >= BACKOFF_MS.size) {
                VelumLog.w(TAG, "pantulan tunnel menyerah setelah ${BACKOFF_MS.size} percobaan")
            }
            releaseClaim(token)
            return
        }
        try {
            activeRetry = retryScheduler().schedule(
                {
                    submit {
                        try {
                            if (VelumTunnel.intentStale(gen) || !wasUpSafe(app)) {
                                releaseClaim(token)
                                return@submit
                            }
                            VelumTunnel.refreshState(app)
                            if (VelumTunnel.state == com.wireguard.android.backend.Tunnel.State.UP) {
                                releaseClaim(token)
                                return@submit
                            }
                            EndpointProbe.refresh(prefs)
                            activeConnection = connection().reconnect(
                                context = app,
                                prefs = prefs,
                                maxWaitMs = VelumEndpointFallback.VERIFIED_HANDSHAKE_WAIT_MS,
                                externallyCancelled = { VelumTunnel.intentStale(gen) }
                            ) { connected ->
                                activeConnection = null
                                if (connected && !VelumTunnel.intentStale(gen)) {
                                    lastBounceMs = SystemClock.elapsedRealtime()
                                    VelumLog.i(TAG, "pantulan tunnel berhasil")
                                    releaseClaim(token)
                                } else if (index + 1 < BACKOFF_MS.size) {
                                    scheduleBounceAttempt(app, prefs, gen, index + 1, token)
                                } else {
                                    VelumLog.w(TAG, "pantulan tunnel menyerah setelah ${BACKOFF_MS.size} percobaan")
                                    releaseClaim(token)
                                }
                            }
                        } catch (e: Exception) {
                            VelumLog.w(TAG, "pantulan tunnel gagal dimulai", e)
                            releaseClaim(token)
                        }
                    }
                },
                BACKOFF_MS[index],
                TimeUnit.MILLISECONDS
            )
        } catch (_: RejectedExecutionException) {
            releaseClaim(token)
        }
    }
}
