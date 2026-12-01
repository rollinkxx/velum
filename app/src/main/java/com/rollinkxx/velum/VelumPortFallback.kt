package com.rollinkxx.velum

/** Kandidat endpoint untuk port fallback resmi WireGuard (500/1701/4500). */
object VelumPortFallback {
    fun candidates(host: String): List<String> =
        VelumUpstream.WG_FALLBACK_PORTS.mapNotNull { VelumEndpointChoice.endpointFor(host, it) }
}
