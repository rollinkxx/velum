package com.rollinkxx.velum

/**
 * Keputusan murni watchdog handshake (T1).
 *
 * Watchdog hanya boleh memicu recovery bila tunnel benar-benar UP, jaringan tervalidasi,
 * perangkat tidak Doze, handshake terakhir sudah basi (> 5 menit), dan cooldown recovery
 * (> 2 menit) sudah lewat. Semua waktu memakai basis yang sama (epoch milidetik, sesuai
 * `latestHandshakeEpochMillis` dari backend).
 */
object TunnelHealthPolicy {
    const val STALE_HANDSHAKE_MS = 300_000L
    const val RECOVERY_COOLDOWN_MS = 120_000L

    fun shouldRecover(
        nowMs: Long,
        latestHandshakeMs: Long,
        tunnelUp: Boolean,
        networkValidated: Boolean,
        deviceIdle: Boolean,
        lastRecoveryMs: Long
    ): Boolean {
        if (!tunnelUp) return false
        if (!networkValidated) return false
        if (deviceIdle) return false
        if (latestHandshakeMs <= 0L) return false
        if (nowMs - latestHandshakeMs <= STALE_HANDSHAKE_MS) return false
        if (nowMs - lastRecoveryMs <= RECOVERY_COOLDOWN_MS) return false
        return true
    }
}
