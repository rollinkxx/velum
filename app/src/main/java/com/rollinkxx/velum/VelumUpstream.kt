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
    const val API_VERSION = "v0a5641"
    const val BASE = "https://api.cloudflareclient.com/$API_VERSION"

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
    const val CLIENT_VERSION = "a-6.38.9-5641"

    /**
     * User-Agent yang diharapkan API registrasi. Sebelumnya `okhttp/3.12.1` —
     * nilai bawaan library, bukan identitas klien, dan mudah dipetakan sebagai
     * klien usang oleh upstream.
     */
    private const val USER_AGENT_PREFIX = "1.1.1.1/6.38.9-5641"

    /**
     * Build.VERSION.RELEASE berbeda antar perangkat (mis. "14", "15.0", "16").
     * Header upstream memakai triplet numerik; normalisasi hanya menambah komponen
     * yang hilang dan tidak mengarang versi OS selain input Android yang diberikan.
     */
    private val ANDROID_RELEASE_PATTERN = Regex("""^(\d+)(?:\.(\d+))?(?:\.(\d+))?.*$""")

    fun normalizedAndroidRelease(release: String): String {
        val value = release.trim()
        val match = ANDROID_RELEASE_PATTERN.find(value)
            ?: return value.ifEmpty { "unknown" }
        val major = match.groupValues[1]
        val minor = match.groupValues[2].ifEmpty { "0" }
        val patch = match.groupValues[3].ifEmpty { "0" }
        return "$major.$minor.$patch"
    }

    fun userAgent(androidRelease: String): String =
        "$USER_AGENT_PREFIX (Android ${normalizedAndroidRelease(androidRelease)})"

    /** Header sesuai profil WARP Android saat ini; tanpa Accept eksplisit. */
    fun apiHeaders(androidRelease: String): Map<String, String> = linkedMapOf(
        "User-Agent" to userAgent(androidRelease),
        "CF-Client-Version" to CLIENT_VERSION
    )

    /**
     * Header yang wajib menyertai setiap pemanggilan API registrasi.
     *
     * Dikumpulkan sebagai satu peta (bukan `setRequestProperty` yang tersebar) supaya
     * apa yang benar-benar dikirim bisa diasertakan unit test tanpa mock HTTP: mengubah
     * satu nilai di sini mengubah seluruh pemanggilan, dan `VelumUpstreamTest` menjaga
     * ketiganya tetap seperti yang diharapkan upstream.
     */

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
