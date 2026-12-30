package com.rollinkxx.velum

import android.content.Context
import android.net.VpnService
import com.wireguard.android.backend.Tunnel

/**
 * Memulihkan sesi saat proses dimulai (AUD-STAB-001).
 *
 * Sebelumnya hanya jalur sambung yang berhasil memasang [ReconnectMonitor], sehingga
 * proses yang mati (crash, LMK, force-stop) meninggalkan `wasUp=true` tanpa siapa pun
 * yang memulihkannya. Pengguna lalu mengira masih terlindungi padahal trafik keluar
 * tanpa tunnel.
 */
object VelumResume {
    private const val TAG = "Velum"

    /** Aman dipanggil berulang; tidak melakukan apa pun bila syarat resume tidak terpenuhi. */
    fun resumeIfNeeded(context: Context) {
        val app = context.applicationContext
        val prefs = try {
            Prefs.of(app)
        } catch (e: KeystoreUnavailableException) {
            VelumLog.w(TAG, "resume dilewati: penyimpanan aman tidak tersedia", e)
            return
        } catch (e: StorageException) {
            VelumLog.w(TAG, "resume dilewati: penyimpanan lokal bermasalah", e)
            return
        }
        val consentMissing = runCatching { VpnService.prepare(app) != null }.getOrDefault(true)
        val boleh = VelumResumePolicy.shouldResume(
            wasUp = prefs.wasUp,
            registered = prefs.isRegistered,
            consentMissing = consentMissing,
            tunnelUp = VelumTunnel.state == Tunnel.State.UP,
            monitorActive = ReconnectMonitor.isActive
        )
        if (!boleh) return
        VelumLog.i(TAG, "resume: niat tersambung tersimpan, memulihkan sesi")
        ReconnectMonitor.ensure(app)
    }
}
