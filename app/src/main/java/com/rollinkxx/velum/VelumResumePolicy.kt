package com.rollinkxx.velum

/**
 * Keputusan murni pemulihan sesi saat proses dimulai (AUD-STAB-001).
 *
 * Resume hanya boleh berjalan bila pengguna memang meminta tersambung (`wasUp`),
 * registrasi masih lengkap, izin VPN masih ada, tunnel belum UP, dan monitor belum
 * aktif. Tanpa syarat terakhir, setiap peluncuran aplikasi akan menambah satu
 * recovery di atas yang sedang berjalan.
 */
object VelumResumePolicy {
    fun shouldResume(
        wasUp: Boolean,
        registered: Boolean,
        consentMissing: Boolean,
        tunnelUp: Boolean,
        monitorActive: Boolean
    ): Boolean = wasUp && registered && !consentMissing && !tunnelUp && !monitorActive
}
