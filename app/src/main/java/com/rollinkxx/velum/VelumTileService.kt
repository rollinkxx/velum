package com.rollinkxx.velum

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.wireguard.android.backend.Tunnel
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/** Ubin pengaturan cepat: menyambung/memutus tanpa membuka aplikasi. */
class VelumTileService : TileService() {

    private val main = Handler(Looper.getMainLooper())
    /** Hanya untuk preflight/aksi disconnect; operasi async memakai worker process-scoped coordinator. */
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var destroyed = false

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    /** Shutdown hanya executor milik service; coordinator tidak dimiliki lifecycle tile. */
    override fun onDestroy() {
        destroyed = true
        worker.shutdown()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext
        try {
            worker.execute {
                try {
                    val prefs = Prefs.of(app)
                    // State lokal di-reset saat proses lahir ulang; backend adalah sumber kebenaran.
                    VelumTunnel.refreshState(app)
                    val wasUp = VelumTunnel.state == Tunnel.State.UP
                    if (!wasUp && VpnService.prepare(app) != null) {
                        openApp()
                        updateTile()
                        return@execute
                    }
                    if (!wasUp && !prefs.isRegistered) {
                        // Registrasi membutuhkan UI. Membuka layar bukan intent koneksi baru.
                        openApp()
                    } else if (wasUp) {
                        val cancel = VelumTunnel.cancelIntent(prefs)
                        ReconnectMonitor.stop(app)
                        if (!VelumTunnel.intentStale(cancel.gen)) {
                            if (VelumIntentPolicy.shouldReportCancelFailure(cancel.persisted)) {
                                VelumLog.w(TAG, "niat putus ubin tidak dapat disimpan")
                            }
                            VelumTunnel.down(app)
                        }
                    } else {
                        // Preflight endpoint tetap di worker; semua operasi tunnel/handshake
                        // setelah ini dimiliki oleh coordinator cancellable.
                        val gen = VelumTunnel.bumpIntent()
                        EndpointProbe.refresh(prefs)
                        if (VelumTunnel.intentStale(gen)) {
                            VelumLog.i(TAG, "aksi ubin (sambung) dibatalkan: ada niat yang lebih baru")
                        } else {
                            startAsyncConnect(app, prefs, gen)
                        }
                    }
                } catch (e: Exception) {
                    VelumLog.w(TAG, "aksi ubin gagal", e)
                }
                updateTile()
            }
        } catch (_: RejectedExecutionException) {
            // Service sudah dihancurkan sebelum pekerjaan preflight mulai.
        }
    }

    /** Menyerahkan koneksi ke coordinator; callback backend tidak memanggil API UI langsung. */
    private fun startAsyncConnect(app: Context, prefs: Prefs, gen: Int) {
        try {
            // Coordinator berskala proses: worker milik service di-shutdown di onDestroy
            // (mis. panel pengaturan cepat ditutup), dan bila dipakai di sini sambungan
            // yang sedang menunggu handshake ikut gagal lalu tunnel diturunkan.
            VelumAsync.connection().connect(
                context = app,
                prefs = prefs,
                maxWaitMs = VelumConnectionContract.HANDSHAKE_WAIT_MS,
                externallyCancelled = { VelumTunnel.intentStale(gen) }
            ) { connected ->
                if (VelumTunnel.intentStale(gen)) {
                    VelumLog.i(TAG, "aksi ubin sambung usang: ada niat yang lebih baru")
                } else if (connected && VelumTunnel.markUpIfCurrent(prefs, gen)) {
                    ReconnectMonitor.ensure(app)
                } else if (!VelumTunnel.intentStale(gen)) {
                    if (VelumTunnel.clearUpIfCurrent(prefs, gen)) {
                        runCatching { VelumTunnel.down(app) }
                        ReconnectMonitor.stop(app)
                    }
                    VelumLog.w(TAG, "aksi ubin sambung gagal: handshake tidak terbukti")
                }
                updateTile()
            }
        } catch (e: Exception) {
            if (VelumTunnel.clearUpIfCurrent(prefs, gen)) {
                runCatching { VelumTunnel.down(app) }
                ReconnectMonitor.stop(app)
            }
            VelumLog.w(TAG, "aksi ubin sambung gagal dimulai", e)
            updateTile()
        }
    }

    private fun updateTile() {
        main.post {
            if (destroyed) return@post
            val tile = qsTile ?: return@post
            tile.state = if (VelumTunnel.state == Tunnel.State.UP) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.updateTile()
        }
    }

    private fun refreshTileState() {
        try {
            worker.execute {
                runCatching { VelumTunnel.refreshState(applicationContext) }
                updateTile()
            }
        } catch (_: RejectedExecutionException) {
            // onStartListening raced with service shutdown; next instance refreshes state.
        }
    }

    /** Membuka aplikasi untuk meminta persetujuan VPN atau menyelesaikan registrasi. */
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        // onClick/preflight berjalan di worker; TileService meminta startActivityAndCollapse
        // dipanggil dari main thread. Posting juga membuat destroyed-check berlaku sebelum
        // panel QS yang sudah ditutup mencoba membuka activity.
        main.post {
            if (destroyed) return@post
            val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) {
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, flags))
            } else {
                // startActivity() biasa TIDAK menutup panel pengaturan cepat, sehingga
                // aplikasi terbuka di belakangnya. startActivityAndCollapse(Intent) ada
                // sejak API 24 dan justru bertugas menutup panel; ia deprecated di API 34
                // dan melempar UnsupportedOperationException di sana, karena itu guard di atas.
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }

    private companion object {
        const val TAG = "Velum"
    }
}
