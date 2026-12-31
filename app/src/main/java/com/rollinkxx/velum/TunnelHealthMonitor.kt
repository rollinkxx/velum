package com.rollinkxx.velum

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.PowerManager
import android.os.SystemClock
import com.wireguard.android.backend.Tunnel
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Watchdog handshake (T1): selama tunnel UP, periksa tiap [CHECK_INTERVAL_MS] apakah
 * handshake WireGuard sudah basi. Bila [TunnelHealthPolicy] setuju, minta recovery lewat
 * jalur yang sama dengan [ReconnectMonitor] (claim + backoff), bukan state machine baru.
 *
 * Satu thread daemon, tanpa wakelock. Saat perangkat Doze (`isDeviceIdleMode`) watchdog
 * tidak memicu recovery agar tidak melawan penghematan daya sistem.
 */
object TunnelHealthMonitor {
    private const val TAG = "Velum"
    internal const val CHECK_INTERVAL_MS = 30_000L

    @Volatile private var scheduler: ScheduledExecutorService? = null
    @Volatile private var future: ScheduledFuture<*>? = null
    @Volatile private var appContext: Context? = null
    @Volatile private var lastRecoveryMs = 0L
    @Volatile private var prevEpochMs = 0L
    @Volatile private var prevElapsedMs = 0L

    /** Mulai watchdog; idempotent. Dipanggil saat tunnel UP. */
    @Synchronized
    fun start(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (scheduler != null) return
        val exec = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "velum-health").apply { isDaemon = true }
        }
        scheduler = exec
        future = exec.scheduleWithFixedDelay(
            { tick() },
            CHECK_INTERVAL_MS,
            CHECK_INTERVAL_MS,
            TimeUnit.MILLISECONDS
        )
    }

    /** Hentikan watchdog; idempotent. Dipanggil saat tunnel DOWN/disconnect/stop. */
    @Synchronized
    fun stop() {
        future?.cancel(false)
        future = null
        scheduler?.shutdownNow()
        scheduler = null
        appContext = null
        prevEpochMs = 0L
        prevElapsedMs = 0L
    }

    private fun tick() {
        try {
            val app = appContext ?: return
            if (VelumTunnel.state != Tunnel.State.UP) {
                stop()
                return
            }
            val epochMs = System.currentTimeMillis()
            val elapsedMs = SystemClock.elapsedRealtime()
            val upSinceMs = VelumTunnel.upSinceElapsedMs
            val sessionAgeMs = if (upSinceMs > 0L) (elapsedMs - upSinceMs).coerceAtLeast(0L) else 0L
            val action = TunnelHealthPolicy.evaluate(
                nowEpochMs = epochMs,
                nowElapsedMs = elapsedMs,
                prevEpochMs = prevEpochMs,
                prevElapsedMs = prevElapsedMs,
                latestHandshakeMs = VelumTunnel.traffic(app)?.latestHandshakeMs ?: 0L,
                sessionAgeMs = sessionAgeMs,
                tunnelUp = VelumTunnel.state == Tunnel.State.UP,
                networkValidated = networkValidated(app),
                deviceIdle = deviceIdle(app),
                lastRecoveryMs = lastRecoveryMs
            )
            prevEpochMs = epochMs
            prevElapsedMs = elapsedMs
            when (action) {
                TunnelHealthPolicy.HealthAction.SKIP_CLOCK_JUMP -> {
                    VelumLog.w(TAG, "watchdog: lompatan jam terdeteksi, lewati tick")
                    lastRecoveryMs = epochMs
                }
                TunnelHealthPolicy.HealthAction.RECOVER -> {
                    lastRecoveryMs = epochMs
                    VelumLog.w(TAG, "watchdog: handshake basi atau tidak pernah ada, meminta recovery")
                    ReconnectMonitor.requestRecovery("watchdog-handshake")
                }
                TunnelHealthPolicy.HealthAction.NONE -> Unit
            }
        } catch (e: Exception) {
            // Satu kegagalan tidak boleh mematikan watchdog; cek berikutnya tetap jalan.
            VelumLog.w(TAG, "watchdog tick gagal", e)
        }
    }

    /** Jaringan dasar (bukan VPN) yang tervalidasi; watchdog tidak memicu tanpa ini. */
    private fun networkValidated(app: Context): Boolean = try {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        cm?.allNetworks?.any { network ->
            val caps = cm.getNetworkCapabilities(network) ?: return@any false
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } == true
    } catch (e: Exception) {
        VelumLog.d(TAG, "validasi jaringan tidak terbaca", e)
        false
    }

    private fun deviceIdle(app: Context): Boolean = try {
        app.getSystemService(PowerManager::class.java)?.isDeviceIdleMode == true
    } catch (e: Exception) {
        VelumLog.d(TAG, "status Doze tidak terbaca", e)
        false
    }
}
