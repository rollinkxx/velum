package com.rollinkxx.velum

import android.content.Context

/**
 * Fallback endpoint untuk jalur sambung otomatis.
 *
 * **Status pemakaian (penting sebelum mengubah):** produksi memakai
 * [VelumAsyncConnection], yang memakai [portCandidates], [rankedEndpointCandidates], dan
 * [rememberWorkingEndpoint] di sini. Fungsi sinkron [tryPortFallback] dan
 * [tryValidatedEndpointFallback] adalah warisan jalur lama
 * ([VelumConnectionContract.connect]) dan **tidak dipanggil produksi**; keduanya
 * dipertahankan sementara sebagai referensi yang teruji unit, bukan sebagai jalur aktif.
 */
object VelumEndpointFallback {
    private const val TAG = "Velum"

    /** Batas kandidat port resmi yang dicoba per host. */
    const val MAX_PORT_FALLBACKS = 3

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
     * Mencoba port fallback resmi Cloudflare (UDP 500/1701/4500) pada host yang gagal
     * handshake 2408. Setiap kandidat diverifikasi handshake; hanya pemenang yang
     * dipromosikan. Endpoint manual tidak pernah diubah portnya.
     */
    @Deprecated("Jalur sinkron legacy; produksi memakai VelumAsyncConnection")
    fun tryPortFallback(
        context: Context,
        prefs: Prefs,
        attemptedEndpoint: String?,
        cancelled: () -> Boolean
    ): Boolean {
        if (!prefs.manualEndpoint.isNullOrBlank()) return false
        val host = attemptedEndpoint?.let(VelumFormat::hostPart)?.takeIf { it.isNotEmpty() }
            ?: prefs.effectiveEndpoint?.let(VelumFormat::hostPart)?.takeIf { it.isNotEmpty() }
            ?: return false
        val candidates = VelumPortFallback.candidates(portHost(host, prefs)).take(MAX_PORT_FALLBACKS)
        if (candidates.isEmpty()) return false
        for (endpoint in candidates) {
            if (cancelled()) return false
            val port = endpoint.substringAfterLast(':').toIntOrNull() ?: continue
            if (!EndpointProbe.applyPortCandidate(prefs, portHost(host, prefs), port)) continue
            val ok = try {
                VelumConnectionContract.reconnect(
                    context,
                    prefs,
                    VERIFIED_HANDSHAKE_WAIT_MS,
                    cancelled
                )
            } catch (e: Exception) {
                VelumLog.w(TAG, "gagal membangun ulang dengan port fallback", e)
                false
            }
            if (ok && !cancelled()) {
                EndpointProbe.promotePendingCandidate(prefs)
                rememberWorkingEndpoint(prefs)
                VelumLog.d(TAG, "port fallback terverifikasi: $endpoint")
                return true
            }
            EndpointProbe.discardPendingCandidate(prefs)
            if (!cancelled()) prefs.workingEndpoint = null
        }
        return false
    }

    /**
     * Kandidat tercepat gagal handshake: coba kandidat terukur berikutnya satu per satu,
     * masing-masing DIVERIFIKASI dengan handshake WireGuard singkat.
     *
     * Pengukuran RTT dilakukan sekali; kandidat yang tidak lolos TCP:443 tetap ikut
     * dicoba karena probe TCP bukan bukti bahwa UDP WireGuard diblokir. Keputusan
     * urutan dan pemenang ada di [VelumVerifiedChoice] (murni, teruji unit).
     */
    @Deprecated("Jalur sinkron legacy; produksi memakai VelumAsyncConnection")
    fun tryValidatedEndpointFallback(
        context: Context,
        prefs: Prefs,
        cancelled: () -> Boolean
    ): Boolean {
        if (!prefs.manualEndpoint.isNullOrBlank()) return false
        val failingHost = prefs.effectiveEndpoint?.let(VelumFormat::hostPart)
        val ranked = EndpointProbe.measureRanked(prefs, includeUnprobed = true)
        val hasil = VelumVerifiedChoice.pickVerified(
            ranked = ranked,
            skip = failingHost,
            maxCandidates = MAX_ENDPOINT_FALLBACKS
        ) { host ->
            if (cancelled() || !EndpointProbe.applyCandidate(prefs, host, failingHost)) {
                return@pickVerified false
            }
            val ok = try {
                VelumConnectionContract.reconnect(
                    context,
                    prefs,
                    VERIFIED_HANDSHAKE_WAIT_MS,
                    cancelled
                )
            } catch (e: Exception) {
                VelumLog.w(TAG, "gagal membangun ulang dengan kandidat endpoint", e)
                false
            }
            if (ok && !cancelled()) {
                EndpointProbe.promotePendingCandidate(prefs)
                rememberWorkingEndpoint(prefs)
                true
            } else {
                EndpointProbe.discardPendingCandidate(prefs)
                prefs.workingEndpoint = null
                false
            }
        }
        if (cancelled()) {
            EndpointProbe.discardPendingCandidate(prefs)
            return false
        }
        if (hasil.winner == null) {
            VelumLog.d(
                TAG,
                "rotasi tervalidasi: tidak ada kandidat yang lolos handshake " +
                    "(dicoba: ${hasil.attempted.size})"
            )
            return false
        }
        VelumLog.d(
            TAG,
            "endpoint terverifikasi handshake: ${prefs.effectiveEndpoint} " +
                "(${hasil.attempted.size} dicoba)"
        )
        return true
    }

    /** Kandidat port resmi yang dapat dicoba oleh state machine asynchronous. */
    fun portCandidates(attemptedEndpoint: String?, prefs: Prefs): List<String> {
        if (!prefs.manualEndpoint.isNullOrBlank()) return emptyList()
        val host = attemptedEndpoint?.let(VelumFormat::hostPart)?.takeIf { it.isNotEmpty() }
            ?: prefs.effectiveEndpoint?.let(VelumFormat::hostPart)?.takeIf { it.isNotEmpty() }
            ?: return emptyList()
        return VelumPortFallback.candidates(portHost(host, prefs)).take(MAX_PORT_FALLBACKS)
    }

    private fun portHost(host: String, prefs: Prefs): String =
        VelumPortFallback.hostFor(
            host,
            VelumProbePolicy.candidatesFor(prefs.dohCandidates, VelumUpstream.CANDIDATES)
        )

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
