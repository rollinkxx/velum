package com.rollinkxx.velum

/**
 * Konstanta yang mengikuti layanan upstream (Cloudflare WARP) — sengaja dikumpulkan
 * di satu berkas. Bila upstream mengubah versi API, endpoint, atau rentang anycast,
 * cukup satu tempat yang disentuh dan risikonya terlihat jelas saat review.
 *
 * Catatan: nilai-nilai ini berada di luar kendali aplikasi. Bila upstream menolak
 * klien ini (lihat [isClientRejected]), aplikasi menampilkan pesan yang menyuruh
 * pengguna memeriksa pembaruan, bukan sekadar "gagal".
 */
object VelumUpstream {

    /** Basis API registrasi perangkat (gaya wgcf). */
    const val BASE = "https://api.cloudflareclient.com/v0a2158"

    /**
     * Versi klien yang dikirim lewat header `CF-Client-Version`.
     *
     * Nilai sebelumnya (`a-6.10-2158`, aplikasi Android era 2022) berisiko ditolak
     * upstream dengan HTTP 426/403: Cloudflare menghentikan penerimaan versi yang
     * terlalu tua. Nilai ini mengikuti yang dikirim klien resmi saat ini (referensi:
     * proyek wgcf yang memakai model header yang sama).
     */
    // TODO: refresh header version periodically — selaraskan dengan klien resmi/wgcf
    //  begitu isClientRejected mulai terlihat di lapangan (HTTP 403/426).
    const val CLIENT_VERSION = "a-6.35-4471"

    /**
     * User-Agent yang diharapkan API registrasi. Sebelumnya `okhttp/3.12.1` —
     * nilai bawaan library, bukan identitas klien, dan mudah dipetakan sebagai
     * klien usang oleh upstream.
     */
    const val USER_AGENT = "WARP for Android"

    /**
     * Header yang wajib menyertai setiap pemanggilan API registrasi.
     *
     * Dikumpulkan sebagai satu peta (bukan `setRequestProperty` yang tersebar) supaya
     * apa yang benar-benar dikirim bisa diasertakan unit test tanpa mock HTTP: mengubah
     * satu nilai di sini mengubah seluruh pemanggilan, dan `VelumUpstreamTest` menjaga
     * ketiganya tetap seperti yang diharapkan upstream.
     */
    val API_HEADERS: Map<String, String> = linkedMapOf(
        "User-Agent" to USER_AGENT,
        "CF-Client-Version" to CLIENT_VERSION,
        "Accept" to "application/json"
    )

    /**
     * Pasangan identitas klien yang dikirim ke API registrasi.
     *
     * Satu pasangan tidak cukup: kedua nilai ini adalah tebakan terhadap apa yang
     * diterima upstream, dan upstream bisa menolak salah satunya kapan saja tanpa
     * pemberitahuan. Karena itu API dicoba dengan beberapa profil berurutan.
     */
    data class HeaderProfile(val userAgent: String, val clientVersion: String) {
        val headers: Map<String, String>
            get() = linkedMapOf(
                "User-Agent" to userAgent,
                "CF-Client-Version" to clientVersion,
                "Accept" to "application/json"
            )
    }

    /** Profil era wgcf (dipakai aplikasi ini sebelum 0c0fa71). */
    val PROFILE_LEGACY = HeaderProfile("okhttp/3.12.1", "a-6.10-2158")

    /** Profil yang diperkenalkan 0c0fa71 (identik dengan [API_HEADERS]). */
    val PROFILE_CURRENT = HeaderProfile(USER_AGENT, CLIENT_VERSION)

    /** Urutan percobaan; profil yang terakhir diterima dicoba lebih dulu. */
    val PROFILES: List<HeaderProfile> = listOf(PROFILE_LEGACY, PROFILE_CURRENT)

    /**
     * Penolakan yang layak dicoba ulang dengan profil lain. 401 hanya relevan untuk
     * panggilan tanpa token (registrasi); dengan token ia berarti token tidak sah,
     * bukan header salah. 404 sengaja tidak termasuk: pada `/reg/{id}` ia berarti
     * perangkat tidak ada.
     */
    fun isProfileRetryable(code: Int, authenticated: Boolean): Boolean =
        code == 403 || code == 410 || code == 426 || (code == 401 && !authenticated)

    /**
     * Menjalankan [attempt] dengan profil bergantian mulai dari [start]; berhenti pada
     * keberhasilan pertama. Hanya penolakan yang [isProfileRetryable] yang berpindah
     * profil, kegagalan lain (jaringan, 5xx, 429) dilempar apa adanya. Bila semua
     * profil ditolak, penolakan terakhir dilempar.
     *
     * @param onAccepted dipanggil dengan indeks profil yang diterima.
     */
    fun <T> withProfiles(
        authenticated: Boolean,
        start: Int = 0,
        onRejected: (HeaderProfile, VelumApi.HttpError) -> Unit = { _, _ -> },
        onAccepted: (Int) -> Unit = {},
        attempt: (HeaderProfile) -> T
    ): T {
        val n = PROFILES.size
        var last: VelumApi.HttpError? = null
        for (offset in 0 until n) {
            val index = ((start % n) + n + offset) % n
            val profile = PROFILES[index]
            try {
                val result = attempt(profile)
                onAccepted(index)
                return result
            } catch (e: VelumApi.HttpError) {
                if (!isProfileRetryable(e.code, authenticated)) throw e
                last = e
                onRejected(profile, e)
            }
        }
        throw last ?: IllegalStateException("tidak ada profil header")
    }

    /** Endpoint cadangan bila registrasi tidak mengembalikan endpoint. */
    const val DEFAULT_ENDPOINT = "engage.cloudflareclient.com:2408"

    /**
     * Port WireGuard resmi: default 2408, fallback 500/1701/4500.
     * Sumber: Cloudflare One Client with firewall (WARP ingress IP).
     */
    const val WG_PORT = 2408
    val WG_FALLBACK_PORTS: List<Int> = listOf(500, 1701, 4500)

    /**
     * Kandidat anycast WARP yang dikenal, dipakai `EndpointProbe`.
     *
     * Urutan: IPv4 resmi/konsumer, IPv6 resmi `2606:4700:100::/48`, lalu kandidat
     * komunitas. MASQUE (`162.159.197.0/24`) dan Zero Trust tidak termasuk karena
     * Velum hanya memakai WireGuard.
     */
    val CANDIDATES: List<String> = listOf(
        "162.159.192.1",
        "162.159.193.1",
        "2606:4700:100::1",
        "2606:4700:100::2",
        "2606:4700:100::3",
        "162.159.195.1",
        "188.114.96.1",
        "188.114.97.1",
        "188.114.98.1",
        "188.114.99.1",
        "2606:4700:d0::a29f:c007"
    )

    /**
     * Kode HTTP yang berarti klien ini tidak lagi diterima layanan: mengulang
     * permintaan tidak ada gunanya, yang dibutuhkan pembaruan aplikasi.
     */
    fun isClientRejected(code: Int): Boolean =
        code == 401 || code == 403 || code == 404 || code == 410 || code == 426
}
