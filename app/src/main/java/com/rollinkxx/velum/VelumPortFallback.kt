package com.rollinkxx.velum

/** Kebijakan port alternatif WireGuard, dibatasi pada port fallback resmi Cloudflare. */
object VelumPortFallback {

    val ports: List<Int> get() = VelumUpstream.WG_FALLBACK_PORTS

    /**
     * Bentuk endpoint untuk port cadangan. Hanya ingress WARP yang diizinkan;
     * host arbitrer dan port di luar daftar resmi ditolak.
     */
    fun endpointFor(host: String, port: Int): String? {
        if (port !in ports) return null
        val normalizedHost = host.trim().removeSurrounding("[", "]")
        if (!VelumProbePolicy.isWarpIngressHost(normalizedHost)) return null
        val safeHost = if (VelumFormat.isIpv6(normalizedHost)) "[$normalizedHost]" else normalizedHost
        return "$safeHost:$port"
    }

    /** Semua endpoint fallback, dengan urutan yang konsisten dan tanpa duplikasi. */
    fun endpointsFor(host: String): List<String> =
        ports.mapNotNull { endpointFor(host, it) }.distinct()
}
