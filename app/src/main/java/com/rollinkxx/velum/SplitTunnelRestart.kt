package com.rollinkxx.velum

import android.content.Context
import com.wireguard.android.backend.Tunnel
import java.util.concurrent.RejectedExecutionException

/**
 * Menerapkan perubahan split tunnel ke tunnel yang sedang UP.
 *
 * Sakelar dan daftar pengecualian hanya dibaca saat tunnel dibangun, jadi bila tunnel
 * UP ia harus dibangun ulang. Dua hal yang dulu salah pada jalur ini: kegagalan `up()`
 * setelah `down()` hanya dicatat ke log (pengguna tidak tahu sambungannya putus), dan
 * restart dijalankan pada executor milik Activity yang bisa `shutdown()` di tengah
 * jalan sehingga langkah berikutnya ditolak.
 *
 * [apply] adalah inti murni yang dapat diuji tanpa Android: ia memutuskan perlu-tidaknya
 * restart dan memetakan hasilnya. [submit] menyerahkan pekerjaan ke [VelumAsync.worker]
 * (proses-scoped, satu thread) agar serial dan tidak ditolak saat Activity ditutup.
 */
internal object SplitTunnelRestart {

    enum class Status { SKIPPED_TUNNEL_DOWN, SKIPPED_UNCHANGED, APPLIED, FAILED }

    data class Outcome(val status: Status, val error: Throwable? = null) {
        val failed: Boolean get() = status == Status.FAILED
    }

    /** Restart hanya bila tunnel UP dan pengecualian efektif benar-benar berubah. */
    fun requiresRestart(tunnelUp: Boolean, before: Set<String>, after: Set<String>): Boolean =
        tunnelUp && before != after

    /** Resource pesan yang harus terlihat pengguna untuk [outcome]; null bila tidak ada. */
    fun messageRes(outcome: Outcome): Int? =
        if (outcome.failed) R.string.split_tunnel_restart_failed else null

    /**
     * Jalankan perubahan pada thread pemanggil (latar). [reconcile] dipanggil setelah
     * percobaan, termasuk saat gagal, agar state lokal mengikuti backend. Pada jalur
     * gagal `refreshState` juga memicu pemulihan aman yang sudah ada bila izin VPN
     * masih ada; bila izin dicabut, niat sambung dibatalkan (lihat `VelumTunnel`).
     */
    fun apply(
        tunnelUp: Boolean,
        before: Set<String>,
        after: Set<String>,
        restart: () -> Unit,
        reconcile: () -> Unit
    ): Outcome {
        if (!tunnelUp) return Outcome(Status.SKIPPED_TUNNEL_DOWN)
        if (!requiresRestart(tunnelUp, before, after)) return Outcome(Status.SKIPPED_UNCHANGED)
        return try {
            restart()
            runCatching { reconcile() }
            Outcome(Status.APPLIED)
        } catch (e: Exception) {
            runCatching { reconcile() }
            Outcome(Status.FAILED, e)
        }
    }

    /** Menyerahkan pekerjaan ke worker proses; false bila executor menolak (tidak normal). */
    fun submit(block: () -> Unit): Boolean = try {
        VelumAsync.worker.execute(block)
        true
    } catch (_: RejectedExecutionException) {
        false
    }

    /*
     * Seam Android. Override hanya dipakai unit test Robolectric agar jalur gagal dapat
     * diuji tanpa backend VPN nyata; produksi selalu memakai implementasi bawaan.
     */

    @Volatile
    internal var restartOverride: ((Context, Prefs) -> Unit)? = null

    @Volatile
    internal var refreshOverride: ((Context) -> Tunnel.State)? = null

    @Volatile
    internal var tunnelUpOverride: Boolean? = null

    @Volatile
    internal var installedOverride: ((String) -> Boolean)? = null

    internal fun restart(context: Context, prefs: Prefs) {
        restartOverride?.invoke(context, prefs)
            ?: VelumTunnel.restart(context, prefs) { prefs.wasUp }
    }

    internal fun reconcile(context: Context) {
        refreshOverride?.invoke(context) ?: VelumTunnel.refreshState(context)
    }

    internal fun isTunnelUp(): Boolean =
        tunnelUpOverride ?: (VelumTunnel.state == Tunnel.State.UP)

    internal fun installed(context: Context): (String) -> Boolean {
        installedOverride?.let { return it }
        val pm = context.applicationContext.packageManager
        return { pkg -> runCatching { pm.getApplicationInfo(pkg, 0) }.isSuccess }
    }

    internal fun resetForTest() {
        restartOverride = null
        refreshOverride = null
        tunnelUpOverride = null
        installedOverride = null
    }
}
