package com.rollinkxx.velum

import android.content.Context
import android.net.VpnService
import com.wireguard.android.backend.GoBackend
import java.util.concurrent.Executor

/** Keputusan murni agar jalur Always-on dapat diuji tanpa Android/service. */
internal object VelumAlwaysOnPolicy {
    fun canStart(registered: Boolean, consentMissing: Boolean): Boolean =
        registered && !consentMissing
}

/** Titik sambung jalur Always-on; seam uji menggantikannya tanpa VPN nyata. */
internal interface VelumAlwaysOnConnector {
    fun connect(context: Context, prefs: Prefs, intentGen: Int, onResult: (Boolean) -> Unit)
}

/**
 * Menyambungkan tunnel ketika sistem memulai VpnService karena pengaturan
 * **Always-on VPN**. Tanpa callback ini library hanya mencatat
 * "Service started by Always-on VPN feature" dan tidak membangun interface; pengguna
 * tetap mengira terlindungi padahal trafik bisa keluar langsung.
 *
 * Callback sengaja TIDAK memeriksa `Prefs.wasUp`: Always-on adalah niat sistem yang
 * lebih baru daripada memo tombol terakhir. Bila pengguna mematikan Always-on di
 * Settings, sistem berhenti memulai service dan pemutusan manual tetap berlaku.
 */
internal object VelumAlwaysOn {
    private const val TAG = "Velum"

    /** Seam uji: kerja Always-on dijalankan di sini (bawaan: worker proses). */
    internal var executor: Executor = VelumAsync.worker

    /** Seam uji: pembuka [Prefs] (AndroidKeyStore tidak tersedia di JVM). */
    internal var prefsLoader: (Context) -> Prefs = { Prefs.of(it) }

    /** Seam uji: gerbang persetujuan VPN sistem. */
    internal var consentMissing: (Context) -> Boolean = { VpnService.prepare(it) != null }

    /** Seam uji: penyambung tunnel. */
    internal var connector: VelumAlwaysOnConnector = ProductionConnector

    fun install(context: Context) {
        val app = context.applicationContext
        try {
            GoBackend.setAlwaysOnCallback {
                // onStartCommand berjalan di main thread; callback hanya mengantre.
                startAsync(app)
            }
        } catch (t: Throwable) {
            // Application.onCreate tidak boleh gagal total hanya karena integrasi opsional ini.
            VelumLog.w(TAG, "callback Always-on tidak dapat dipasang", t)
        }
    }

    /**
     * Titik masuk callback Always-on. Pembukaan [Prefs], gerbang
     * [VelumAlwaysOnPolicy], `bumpIntent`, dan penyambungan berjalan di [executor],
     * sehingga pemanggil (main thread `onStartCommand`) kembali tanpa I/O maupun binder.
     */
    internal fun startAsync(context: Context) {
        val app = context.applicationContext
        executor.execute { start(app) }
    }

    private fun start(context: Context) {
        val prefs = try {
            prefsLoader(context)
        } catch (e: KeystoreUnavailableException) {
            VelumLog.w(TAG, "Always-on dibatalkan: penyimpanan aman tidak tersedia", e)
            return
        } catch (e: StorageException) {
            VelumLog.w(TAG, "Always-on dibatalkan: penyimpanan lokal bermasalah", e)
            return
        }
        if (!VelumAlwaysOnPolicy.canStart(
                registered = prefs.isRegistered,
                consentMissing = consentMissing(context)
            )
        ) {
            VelumLog.w(TAG, "Always-on dilewati: belum terdaftar atau persetujuan VPN tidak ada")
            return
        }
        // Naikkan niat hanya setelah lolos gerbang: permintaan Always-on yang tidak bisa
        // dijalankan tidak boleh membatalkan niat Putuskan pengguna yang sedang berjalan.
        val gen = VelumTunnel.bumpIntent()

        connector.connect(context, prefs, gen) { connected ->
            if (VelumTunnel.intentStale(gen)) return@connect
            if (connected) {
                if (!VelumTunnel.markUpIfCurrent(prefs, gen)) {
                    VelumLog.w(TAG, "Always-on: memo koneksi tidak dapat disimpan")
                    return@connect
                }
                ReconnectMonitor.ensure(context)
                VelumLog.i(TAG, "Always-on: tunnel tersambung dan handshake terbukti")
            } else {
                VelumLog.w(TAG, "Always-on: handshake tidak terbukti")
                if (VelumIntentPolicy.shouldDownAfterFailedConnect(false, VelumTunnel.desiredUp)) {
                    runCatching { VelumTunnel.down(context) }
                }
                // Always-on adalah niat sistem: catat agar monitor jaringan dapat mencoba
                // lagi setelah jaringan pulih, bukan menyerah pada satu kegagalan.
                runCatching { prefs.setWasUpDurable(true) }
                ReconnectMonitor.ensure(context)
                ReconnectMonitor.recoverIfNeeded(
                    context,
                    VelumRecoveryDecision.Trigger.TUNNEL_DOWN
                )
            }
        }
    }

    /** Mengembalikan seam ke keadaan produksi (dipakai tes). */
    internal fun resetForTest() {
        executor = VelumAsync.worker
        prefsLoader = { Prefs.of(it) }
        consentMissing = { VpnService.prepare(it) != null }
        connector = ProductionConnector
    }

    private object ProductionConnector : VelumAlwaysOnConnector {
        override fun connect(
            context: Context,
            prefs: Prefs,
            intentGen: Int,
            onResult: (Boolean) -> Unit
        ) {
            VelumAsync.connection().connect(
                context = context,
                prefs = prefs,
                maxWaitMs = VelumConnectionContract.HANDSHAKE_WAIT_MS,
                externallyCancelled = { VelumTunnel.intentStale(intentGen) },
                onComplete = onResult
            )
        }
    }
}
