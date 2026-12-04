package com.rollinkxx.velum

/** Kandidat endpoint untuk port fallback resmi WireGuard (500/1701/4500). */
object VelumPortFallback {
    fun candidates(host: String): List<String> =
        VelumUpstream.WG_FALLBACK_PORTS.mapNotNull { VelumEndpointChoice.endpointFor(host, it) }

    /**
     * Host yang dipakai untuk uji port fallback.
     *
     * Hanya IPv4 literal yang dipertahankan. Domain diganti karena DNS jaringan bisa
     * meracuni/memblokirnya (ketiga percobaan memakai resolusi yang sama). IPv6 diganti
     * karena endpoint IPv6 yang gagal di 2408 hampir pasti gagal juga di port lain, dan
     * tiga percobaan sia-sia pada IPv6 menghabiskan anggaran sebelum IPv4 sempat dicoba.
     * Pengganti: IPv4 anycast dari [anycast]; bila tidak ada, [attemptedHost] tetap dipakai.
     */
    fun hostFor(attemptedHost: String, anycast: List<String>): String =
        if (VelumFormat.isIpv4(attemptedHost)) {
            attemptedHost
        } else {
            anycast.firstOrNull(VelumFormat::isIpv4) ?: attemptedHost
        }
}
