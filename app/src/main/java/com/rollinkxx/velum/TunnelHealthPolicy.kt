package com.rollinkxx.velum

/**
 * Keputusan murni watchdog handshake (T1).
 *
 * Watchdog hanya boleh memicu recovery bila tunnel benar-benar UP, jaringan tervalidasi,
 * perangkat tidak Doze, jalur data terbukti mati, dan cooldown recovery (> 2 menit) sudah
 * lewat. Jalur data dianggap mati bila handshake terakhir sudah basi (> 5 menit), atau bila
 * sesi belum pernah handshake sama sekali padahal sudah UP lebih lama dari ambang yang sama
 * (handshake normal terjadi dalam hitungan detik setelah UP). Waktu handshake memakai epoch
 * milidetik dari backend; umur sesi memakai `sessionAgeMs` berbasis `elapsedRealtime` agar
 * perubahan jam dinding tidak memengaruhinya.
 */
object TunnelHealthPolicy {
    const val STALE_HANDSHAKE_MS = 300_000L
    const val RECOVERY_COOLDOWN_MS = 120_000L

    /** Tindakan watchdog untuk satu tick. */
    enum class HealthAction { RECOVER, SKIP_CLOCK_JUMP, NONE }

    /**
     * Keputusan murni satu tick watchdog. Lompatan jam dinding diprioritaskan (lewati tick
     * agar tidak memicu recovery palsu); selain itu recovery hanya bila [shouldRecover].
     *
     * [sessionAgeMs] adalah umur sesi UP saat ini (basis `elapsedRealtime`), bukan jam dinding.
     */
    fun evaluate(
        nowEpochMs: Long,
        nowElapsedMs: Long,
        prevEpochMs: Long,
        prevElapsedMs: Long,
        latestHandshakeMs: Long,
        sessionAgeMs: Long,
        tunnelUp: Boolean,
        networkValidated: Boolean,
        deviceIdle: Boolean,
        lastRecoveryMs: Long
    ): HealthAction {
        if (prevEpochMs != 0L &&
            clockJumped(prevEpochMs, prevElapsedMs, nowEpochMs, nowElapsedMs)
        ) {
            return HealthAction.SKIP_CLOCK_JUMP
        }
        return if (shouldRecover(
                nowMs = nowEpochMs,
                latestHandshakeMs = latestHandshakeMs,
                sessionAgeMs = sessionAgeMs,
                tunnelUp = tunnelUp,
                networkValidated = networkValidated,
                deviceIdle = deviceIdle,
                lastRecoveryMs = lastRecoveryMs
            )
        ) {
            HealthAction.RECOVER
        } else {
            HealthAction.NONE
        }
    }

    fun shouldRecover(
        nowMs: Long,
        latestHandshakeMs: Long,
        sessionAgeMs: Long,
        tunnelUp: Boolean,
        networkValidated: Boolean,
        deviceIdle: Boolean,
        lastRecoveryMs: Long
    ): Boolean {
        if (!tunnelUp) return false
        if (!networkValidated) return false
        if (deviceIdle) return false
        if (latestHandshakeMs <= 0L) {
            // Belum pernah handshake: baru dianggap bukti jalur mati bila sesi sudah lama UP.
            // Sesi muda dibiarkan agar sambung yang baru berjalan tidak dipulihkan palsu.
            if (sessionAgeMs <= STALE_HANDSHAKE_MS) return false
        } else if (nowMs - latestHandshakeMs <= STALE_HANDSHAKE_MS) {
            return false
        }
        if (nowMs - lastRecoveryMs <= RECOVERY_COOLDOWN_MS) return false
        return true
    }

    /**
     * Deteksi lompatan jam dinding (D-04): selisih antara delta epoch dan delta elapsed
     * melebihi [toleranceMs]. Dipakai watchdog agar perubahan jam (manual/NTP) tidak
     * disalahartikan sebagai handshake basi.
     */
    fun clockJumped(
        prevEpochMs: Long,
        prevElapsedMs: Long,
        epochMs: Long,
        elapsedMs: Long,
        toleranceMs: Long = 300_000L
    ): Boolean = kotlin.math.abs((epochMs - prevEpochMs) - (elapsedMs - prevElapsedMs)) > toleranceMs
}
