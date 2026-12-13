package com.rollinkxx.velum

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Menyambung ulang tunnel tanpa campur tangan pengguna pada dua peristiwa:
 * `BOOT_COMPLETED` dan `MY_PACKAGE_REPLACED`.
 *
 * Pekerjaan koneksi dan observasi handshake dimiliki coordinator asynchronous. Receiver
 * mempertahankan PendingResult sampai hasil akhir diagnostik ditulis durable dan monitor
 * reconnect diperbarui, agar proses tidak dilepas sebelum seluruh completion selesai.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return

        // Membuka prefs terenkripsi (dekripsi + migrasi) mahal. Dulu ini berjalan di main
        // thread sebelum goAsync(), sehingga siaran boot bisa melewati batas ANR.
        // goAsync() hanya sah saat siaran asli; pemanggilan langsung (mis. tes) tidak punya
        // PendingResult. Tanpa PendingResult pekerjaan tetap berjalan, hanya tanpa penundaan
        // penghentian proses.
        val pending = runCatching { goAsync() }.getOrNull()
        val appContext = context.applicationContext
        val finished = AtomicBoolean(false)
        val finishOnce = { if (finished.compareAndSet(false, true)) pending?.finish() }

        Thread {
            try {
                resume(appContext, action, finishOnce)
            } catch (e: Exception) {
                VelumLog.w(TAG, "$action: sambung ulang gagal", e)
            } finally {
                finishOnce()
            }
        }.apply { name = "velum-boot" }.start()
    }

    private fun resume(context: Context, action: String?, finishOnce: () -> Unit) {
        val prefs = try {
            Prefs.of(context)
        } catch (e: KeystoreUnavailableException) {
            VelumLog.w(TAG, "$action: sambung ulang dibatalkan: penyimpanan aman tidak tersedia", e)
            return
        }
        if (!prefs.isRegistered || !prefs.wasUp) return
        if (VpnService.prepare(context) != null) {
            VelumLog.w(TAG, "$action: persetujuan VPN tidak ada, sambung ulang dibatalkan")
            prefs.writeBootRecord(
                VelumDiagnostics.encodeBoot(
                    VelumDiagnostics.Boot(
                        VelumDiagnostics.BOOT_NO_VPN, 0L, System.currentTimeMillis()
                    )
                )
            )
            return
        }
        val startElapsed = SystemClock.elapsedRealtime()
        val startEpoch = System.currentTimeMillis()
        val gen = VelumTunnel.bumpIntent()
        val completed = AtomicBoolean(false)

        fun complete(outcome: String) {
            if (!completed.compareAndSet(false, true)) return
            var outcomeToRecord = if (VelumTunnel.intentStale(gen)) {
                VelumDiagnostics.BOOT_SKIPPED
            } else outcome
            try {
                if (outcomeToRecord == VelumDiagnostics.BOOT_OK) {
                    // Coordinator only reports success after a fresh handshake and current intent.
                    if (!VelumTunnel.markUpIfCurrent(prefs, gen)) {
                        outcomeToRecord = if (VelumTunnel.intentStale(gen)) {
                            VelumDiagnostics.BOOT_SKIPPED
                        } else VelumDiagnostics.BOOT_FAIL
                        VelumLog.i(TAG, "$action: memo sukses tidak dapat disimpan")
                        if (!VelumTunnel.intentStale(gen)) ReconnectMonitor.ensure(context)
                    } else {
                        ReconnectMonitor.ensure(context)
                    }
                } else if (!VelumTunnel.intentStale(gen)) {
                    ReconnectMonitor.ensure(context)
                }
                if (outcomeToRecord == VelumDiagnostics.BOOT_FAIL) {
                    VelumLog.w(TAG, "$action: handshake tidak terbukti")
                } else if (outcomeToRecord == VelumDiagnostics.BOOT_SKIPPED) {
                    VelumLog.i(TAG, "$action: sambung ulang dibatalkan: ada niat pengguna yang lebih baru")
                }
            } catch (e: Exception) {
                VelumLog.w(TAG, "$action: finalisasi sambung ulang gagal", e)
            } finally {
                try {
                    // commit sebelum finish(): sesudah PendingResult dilepas, proses boleh dimatikan.
                    prefs.writeBootRecordDurable(
                        VelumDiagnostics.encodeBoot(
                            VelumDiagnostics.Boot(
                                outcomeToRecord,
                                SystemClock.elapsedRealtime() - startElapsed,
                                startEpoch
                            )
                        )
                    )
                } catch (e: Exception) {
                    VelumLog.w(TAG, "$action: gagal merekam hasil boot", e)
                } finally {
                    finishOnce()
                }
            }
        }

        if (VelumTunnel.intentStale(gen)) {
            complete(VelumDiagnostics.BOOT_SKIPPED)
            return
        }
        try {
            VelumAsync.connection().connect(
                context = context,
                prefs = prefs,
                maxWaitMs = VelumConnectionContract.HANDSHAKE_WAIT_MS,
                externallyCancelled = { VelumTunnel.intentStale(gen) }
            ) { connected ->
                complete(if (connected) VelumDiagnostics.BOOT_OK else VelumDiagnostics.BOOT_FAIL)
            }
        } catch (e: Exception) {
            VelumLog.w(TAG, "$action: coordinator sambung ulang gagal dimulai", e)
            complete(VelumDiagnostics.BOOT_FAIL)
        }
    }

    private companion object {
        const val TAG = "Velum"
    }
}
