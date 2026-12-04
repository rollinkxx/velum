package com.rollinkxx.velum

/** Kandidat endpoint untuk port fallback resmi WireGuard (500/1701/4500). */
object VelumPortFallback {
    fun candidates(host: String): List<String> =
        VelumUpstream.WG_FALLBACK_PORTS.mapNotNull { VelumEndpointChoice.endpointFor(host, it) }

    /**
     * Host yang dipakai untuk uji port fallback.
     *
     * Endpoint registrasi berupa nama domain. Bila handshake 2408 gagal karena DNS
     * jaringan meracuni/memblokir domain itu, mengganti port saja tidak menolong:
     * ketiga percobaan memakai resolusi yang sama dan menghabiskan waktu tanpa hasil.
     * Untuk domain, pakai IPv4 anycast dari [anycast] (layanan yang sama) sehingga uji
     * port benar-benar bebas dari DNS. Host literal IP dikembalikan apa adanya.
     */
    fun hostFor(attemptedHost: String, anycast: List<String>): String =
        if (VelumFormat.isIpLiteral(attemptedHost)) {
            attemptedHost
        } else {
            anycast.firstOrNull(VelumFormat::isIpv4) ?: attemptedHost
        }
}
