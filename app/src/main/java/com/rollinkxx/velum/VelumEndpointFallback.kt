package com.rollinkxx.velum

import android.content.Context

/**
 * Fallback endpoint untuk jalur sambung otomatis.
 *
 * Produksi memakai [VelumAsyncConnection], yang mempertahankan port WireGuard
 * tunggal dan hanya memeringkat host alternatif ketika handshake endpoint utama gagal.
 */
object VelumEndpointFallback {
    private const val TAG = "Velum"

    /** Batas kandidat host yang diverifikasi handshake per rotasi. */
    const val MAX_ENDPOINT_FALLBACKS = 3

    /**
     * Batas handshake untuk kandidat pengganti. WireGuard baru mengirim ulang paket
     * initiation setelah 5 detik (REKEY_TIMEOUT); batas 3 detik yang lama berarti satu
     * paket initiation yang hilang di jaringan seluler langsung menggugurkan kandidat
     * yang sebenarnya sehat. 7 detik memberi ruang satu pengiriman ulang.
     */
    const val VERIFIED_HANDSHAKE_WAIT_MS = 7_000L

    /**
     * Mengukur kandidat sekali di worker lalu mengembalikan urutan host yang boleh diuji.
     * Fungsi ini blocking karena probe socket memang blocking; handshake tidak dilakukan di
     * sini dan akan diserahkan ke [VelumHandshakeWatcher] oleh state machine.
     */
    fun rankedEndpointCandidates(prefs: Prefs): List<String> {
        if (!prefs.manualEndpoint.isNullOrBlank()) return emptyList()
        val failingHost = prefs.effectiveEndpoint?.let(VelumFormat::hostPart)
        val ranked = EndpointProbe.measureRanked(prefs, includeUnprobed = true)
        val seen = LinkedHashSet<String>()
        return ranked.filter { host ->
            host != failingHost && seen.add(host)
        }.take(MAX_ENDPOINT_FALLBACKS)
    }

    /** Mencatat endpoint otomatis yang terbukti menghasilkan handshake. */
    fun rememberWorkingEndpoint(prefs: Prefs) {
        val next = VelumProbePolicy.workingEndpointAfterHandshake(
            effective = prefs.effectiveEndpoint,
            manualEndpoint = prefs.manualEndpoint,
            existingWorking = prefs.workingEndpoint
        ) ?: return
        if (prefs.workingEndpoint != next) {
            prefs.workingEndpoint = next
            VelumLog.d(TAG, "endpoint terbukti bekerja: $next")
        }
    }
}
