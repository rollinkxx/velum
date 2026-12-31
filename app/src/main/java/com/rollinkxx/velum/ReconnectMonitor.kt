package com.rollinkxx.velum

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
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
    internal const val DEBOUNCE_MS = 3000L
    /**
     * Jarak minimum antar-recovery saat tunnel DOWN (POT-NET-002). Cukup panjang untuk
     * menahan badai callback jaringan, cukup pendek agar kejadian "jaringan kembali"
     * setelah kegagalan cepat tidak tertunda lama. Kejadian pertama setelah jeda tenang
     * selalu langsung diproses, jadi kasus normal tidak mendapat tambahan latensi.
     */
    internal const val DOWN_RECOVERY_MIN_MS = 5_000L
    internal const val SLOW_RETRY_MS = 300_000L
    internal val BACKOFF_MS = longArrayOf(2000, 5000, 10000, 30000, 60000, 120000, 300000)

    /** Random untuk jitter backoff +-20%; dapat diinjeksi di test. */
    @Volatile internal var random: java.util.Random = java.util.Random()

    @Volatile private var recoveryWorker: ExecutorService? = null
    @Volatile private var retryScheduler: ScheduledExecutorService? = null
    @Volatile private var asyncConnection: VelumAsyncConnection? = null
    @Volatile private var activeConnection: VelumAsyncConnection.Operation? = null
    @Volatile private var activeRetry: ScheduledFuture<*>? = null
    @Volatile private var callback: ConnectivityManager.NetworkCallback? = null

    /**
     * Callback jaringan **di bawah** VPN (AUD-STAB-003). Callback default berhenti
     * melaporkan Wi-Fi/seluler begitu tunnel menjadi jaringan default, sehingga tanpa
     * callback ini handover hanya terdeteksi oleh watchdog 300 dtk.
     */
    @Volatile private var underlayCallback: ConnectivityManager.NetworkCallback? = null
    private val underlayTracker = UnderlayNetworkTracker()
    private val bounceGate = BounceGate(DEBOUNCE_MS, DOWN_RECOVERY_MIN_MS)
    @Volatile private var appContext: Context? = null
    @Volatile private var lastValidated = false

    /** Backoff dengan jitter +-20% di sekitar nilai dasar. */
    internal fun jittered(baseMs: Long): Long =
        (baseMs * (0.8 + random.nextDouble() * 0.4)).toLong()

    /** Future retry aktif saat ini; dipakai pengujian D-01. */
    internal fun activeRetryForTest(): ScheduledFuture<*>? = activeRetry

    /**
     * Seam uji D-01: menjadwalkan retry dengan pola cancel-lalu-jadwalkan yang sama
     * seperti jalur produksi, memakai scheduler nyata (bukan mock).
     */
    internal fun scheduleRetryForTest(delayMs: Long): ScheduledFuture<*>? {
        activeRetry?.cancel(false)
        return try {
            retryScheduler().schedule({ }, delayMs, TimeUnit.MILLISECONDS).also { activeRetry = it }
        } catch (_: RejectedExecutionException) {
            null
        }
    }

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
        appContext = app
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (fromOwnTunnel(app, network)) return
                val caps = cm.getNetworkCapabilities(network)
                val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                lastValidated = validated
                // T2: hanya bounce bila jaringan sudah tervalidasi; jika belum, tunggu
                // onCapabilitiesChanged (mis. captive portal selesai login).
                if (validated) scheduleBounce(app, "tersedia")
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (fromOwnTunnel(app, network)) return
                val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                val prev = lastValidated
                lastValidated = validated
                if (NetworkTriggerPolicy.shouldBounce(prev, validated, false)) {
                    scheduleBounce(app, if (validated) "validated" else "unvalidated")
                }
            }

            override fun onLost(network: Network) {
                if (!fromOwnTunnel(app, network)) scheduleBounce(app, "hilang")
            }
        }
        bounceGate.markUp(SystemClock.elapsedRealtime())
        try {
            cm.registerDefaultNetworkCallback(cb)
        } catch (e: Exception) {
            VelumLog.w(TAG, "gagal mendaftar network callback", e)
            return
        }
        callback = cb
        registerUnderlayCallback(app, cm)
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
        val bawah: ConnectivityManager.NetworkCallback?
        val koneksi: VelumAsyncConnection.Operation?
        val ulang: ScheduledFuture<*>?
        val pekerja: ExecutorService?
        val penjadwal: ScheduledExecutorService?
        val token: Long
        synchronized(this) {
            cb = callback
            callback = null
            bawah = underlayCallback
            underlayCallback = null
            underlayTracker.reset()
            koneksi = activeConnection
            activeConnection = null
            ulang = activeRetry
            activeRetry = null
            pekerja = recoveryWorker
            recoveryWorker = null
            penjadwal = retryScheduler
            retryScheduler = null
            asyncConnection = null
            appContext = null
            lastValidated = false
            token = bouncing.currentToken()
        }
        if (cb != null || bawah != null) {
            val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)
            for (lepas in listOfNotNull(cb, bawah)) {
                try {
                    cm?.unregisterNetworkCallback(lepas)
                } catch (e: Exception) {
                    VelumLog.w(TAG, "gagal melepas network callback", e)
                }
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
        bounceGate.markUp(SystemClock.elapsedRealtime())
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

    /**
     * Mendaftarkan pemantau jaringan bawah (bukan VPN). Kegagalan registrasi tidak
     * boleh menggagalkan monitor utama: tanpa pemantau ini aplikasi tetap pulih lewat
     * callback default dan watchdog, hanya lebih lambat.
     */
    private fun registerUnderlayCallback(app: Context, cm: ConnectivityManager) {
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (fromOwnTunnel(app, network)) return
                val validated = cm.getNetworkCapabilities(network)
                    ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
                if (underlayTracker.onAvailable(validated)) scheduleBounce(app, "bawah-tersedia")
            }

            override fun onLost(network: Network) {
                if (fromOwnTunnel(app, network)) return
                if (underlayTracker.onLost()) scheduleBounce(app, "bawah-hilang")
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (fromOwnTunnel(app, network)) return
                val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                if (underlayTracker.onCapabilitiesChanged(validated)) {
                    scheduleBounce(app, "bawah-validasi")
                }
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        try {
            cm.registerNetworkCallback(request, cb)
            underlayCallback = cb
        } catch (e: Exception) {
            VelumLog.w(TAG, "gagal mendaftar pemantau jaringan bawah", e)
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

    private fun scheduleBounce(app: Context, reason: String) =
        bounce(app, reason, respectDebounce = true)

    /**
     * Recovery yang diminta watchdog handshake (T1). Memakai claim/backoff yang sama
     * dengan pantulan jaringan; debounce dilewati karena watchdog sudah punya cooldown
     * sendiri (120 detik) dan claim tetap mencegah tumpang tindih.
     */
    fun requestRecovery(reason: String) {
        val app = appContext ?: return
        bounce(app, reason, respectDebounce = false)
    }

    private fun bounce(app: Context, reason: String, respectDebounce: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (VelumTunnel.state != com.wireguard.android.backend.Tunnel.State.UP) {
            if (!bounceGate.allow(now, tunnelUp = false, respectDebounce = respectDebounce)) return
            recoverIfNeeded(app, VelumRecoveryDecision.Trigger.NETWORK)
            return
        }
        if (!bounceGate.allow(now, tunnelUp = true, respectDebounce = respectDebounce)) return
        val token = bouncing.tryClaim()
        if (token == 0L) return
        bounceGate.markUp(now)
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
                bounceGate.markUp(SystemClock.elapsedRealtime())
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
        if (VelumTunnel.intentStale(gen) || !wasUpSafe(app)) {
            releaseClaim(token)
            return
        }
        if (index >= BACKOFF_MS.size) {
            // Daftar backoff habis: jangan menyerah. Lepas claim lalu retry lambat
            // tiap SLOW_RETRY_MS selama intent UP dan wasUp.
            VelumLog.w(TAG, "backoff habis; beralih ke retry lambat tiap ${SLOW_RETRY_MS}ms")
            releaseClaim(token)
            scheduleSlowRetry(app, gen)
            return
        }
        try {
            activeRetry?.cancel(false)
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
                                    bounceGate.markUp(SystemClock.elapsedRealtime())
                                    VelumLog.i(TAG, "pantulan tunnel berhasil")
                                    releaseClaim(token)
                                } else {
                                    scheduleBounceAttempt(app, prefs, gen, index + 1, token)
                                }
                            }
                        } catch (e: Exception) {
                            VelumLog.w(TAG, "pantulan tunnel gagal dimulai", e)
                            releaseClaim(token)
                        }
                    }
                },
                jittered(BACKOFF_MS[index]),
                TimeUnit.MILLISECONDS
            )
        } catch (_: RejectedExecutionException) {
            releaseClaim(token)
        }
    }

    /**
     * Retry lambat setelah backoff habis. Claim hanya dipegang selama percobaan, sehingga
     * callback jaringan tetap bisa memicu recovery lebih awal. Berhenti saat intent OFF
     * atau wasUp false; berhenti saat tunnel kembali UP.
     */
    private fun scheduleSlowRetry(app: Context, gen: Int) {
        if (VelumTunnel.intentStale(gen) || !wasUpSafe(app)) return
        try {
            activeRetry?.cancel(false)
            activeRetry = retryScheduler().schedule(
                {
                    submit {
                        if (VelumTunnel.intentStale(gen) || !wasUpSafe(app)) return@submit
                        val token = bouncing.tryClaim()
                        if (token == 0L) {
                            // Recovery lain sedang berjalan; coba lagi nanti.
                            scheduleSlowRetry(app, gen)
                            return@submit
                        }
                        try {
                            VelumTunnel.refreshState(app)
                            if (VelumTunnel.state == com.wireguard.android.backend.Tunnel.State.UP) {
                                releaseClaim(token)
                                return@submit
                            }
                            val prefs = try {
                                Prefs.of(app)
                            } catch (e: Exception) {
                                VelumLog.w(TAG, "retry lambat dibatalkan: penyimpanan tidak tersedia", e)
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
                                    bounceGate.markUp(SystemClock.elapsedRealtime())
                                    VelumLog.i(TAG, "retry lambat berhasil")
                                    releaseClaim(token)
                                } else {
                                    releaseClaim(token)
                                    scheduleSlowRetry(app, gen)
                                }
                            }
                        } catch (e: Exception) {
                            VelumLog.w(TAG, "retry lambat gagal dimulai", e)
                            releaseClaim(token)
                            scheduleSlowRetry(app, gen)
                        }
                    }
                },
                SLOW_RETRY_MS,
                TimeUnit.MILLISECONDS
            )
        } catch (_: RejectedExecutionException) {
            // Scheduler sudah mati (stop); tidak ada yang perlu dijadwalkan.
        }
    }
}

/**
 * Pagar frekuensi pantulan jaringan (POT-NET-002), dipisahkan sebagai kelas murni agar
 * keputusan waktunya dapat diuji di JVM.
 *
 * Saat tunnel UP, pantulan sudah dibatasi tiap [ReconnectMonitor.DEBOUNCE_MS].
 * Saat tunnel DOWN, dulu setiap callback jaringan langsung memanggil `recoverIfNeeded`
 * sebelum pemeriksaan apa pun, sehingga jaringan yang berkedip memicu siklus probe/connect
 * berulang — claim recovery hanya mencegah tumpang-tindih, bukan frekuensi.
 */
internal class BounceGate(
    private val debounceMs: Long,
    private val downRecoveryMinMs: Long
) {
    @Volatile private var lastUpMs = 0L

    /** `null` = belum pernah ada recovery DOWN; kejadian pertama harus langsung diproses. */
    @Volatile private var lastDownMs: Long? = null

    /** Mencatat pantulan tunnel UP yang benar-benar dijalankan (setelah claim dimenangkan). */
    fun markUp(nowMs: Long) {
        lastUpMs = nowMs
    }

    /**
     * Apakah kejadian jaringan ini boleh memicu pekerjaan. Cabang DOWN mencatat waktunya
     * sendiri saat mengizinkan, sehingga pemanggilnya tidak perlu bookkeeping tambahan.
     */
    fun allow(nowMs: Long, tunnelUp: Boolean, respectDebounce: Boolean): Boolean {
        if (!respectDebounce) return true
        if (tunnelUp) return nowMs - lastUpMs >= debounceMs
        // POT-NET-002: cabang DOWN kini ikut dibatasi. Kejadian pertama (belum pernah ada
        // recovery DOWN) selalu lolos, jadi pemulihan saat jaringan benar-benar kembali
        // tidak mendapat latensi tambahan pada kasus normal.
        val last = lastDownMs
        if (last != null && nowMs - last < downRecoveryMinMs) return false
        lastDownMs = nowMs
        return true
    }
}
