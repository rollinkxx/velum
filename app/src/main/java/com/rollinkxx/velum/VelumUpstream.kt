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

    /** Host API registrasi perangkat. Versi path ada di [HeaderProfile.apiVersion]. */
    const val API_HOST = "https://api.cloudflareclient.com"

    /**
     * Klien resmi (referensi: aplikasi 1.1.1.1/WARP Android hasil dekompilasi, `WarpAPI.kt`)
     * memakai path `/v0a{build}/...` dan header `CF-Client-Version: a-{versi}-{build}` dengan
     * angka build yang SAMA (`v0a3837` + `a-6.32-3837`). Kombinasi yang angka buildnya
     * berbeda (mis. path `v0a2158` + header `a-6.35-4471`, kondisi Velum sebelumnya) tidak
     * pernah dikirim klien resmi, jadi tiap profil sekarang membawa path DAN header sendiri
     * sebagai satu kesatuan.
     */
    const val CLIENT_VERSION = "a-6.32-3837"

    /** Versi path API pasangan [CLIENT_VERSION]. */
    const val API_VERSION = "v0a3837"

    /** Basis API untuk profil utama. */
    const val BASE = "$API_HOST/$API_VERSION"

    /**
     * User-Agent klien resmi: bawaan OkHttp 3.12.1 (`okhttp3.internal.Version`). Klien resmi
     * tidak menyetel UA sendiri, jadi inilah yang dilihat upstream dari aplikasi aslinya.
     */
    const val USER_AGENT = "okhttp/3.12.1"

    /**
     * Header yang wajib menyertai setiap pemanggilan API registrasi (profil utama).
     *
     * Dikumpulkan sebagai satu peta supaya apa yang benar-benar dikirim bisa diasertakan
     * unit test tanpa mock HTTP.
     */
    val API_HEADERS: Map<String, String> = linkedMapOf(
        "User-Agent" to USER_AGENT,
        "CF-Client-Version" to CLIENT_VERSION,
        "Accept" to "application/json"
    )

    /**
     * Identitas klien yang dikirim ke API registrasi: User-Agent, `CF-Client-Version`, dan
     * versi path yang harus cocok dengan angka build di header itu.
     *
     * Satu profil tidak cukup: upstream bisa menolak versi tertentu kapan saja tanpa
     * pemberitahuan, jadi API dicoba dengan beberapa profil berurutan.
     */
    data class HeaderProfile(
        val userAgent: String,
        val clientVersion: String,
        val apiVersion: String
    ) {
        val headers: Map<String, String>
            get() = linkedMapOf(
                "User-Agent" to userAgent,
                "CF-Client-Version" to clientVersion,
                "Accept" to "application/json"
            )

        /** Basis URL API untuk profil ini, mis. `https://api.cloudflareclient.com/v0a3837`. */
        val base: String get() = "$API_HOST/$apiVersion"
    }

    /** Profil yang sama persis dengan klien resmi hasil dekompilasi (path, versi, UA). */
    val PROFILE_OFFICIAL = HeaderProfile(USER_AGENT, CLIENT_VERSION, API_VERSION)

    /** Profil era wgcf (path dan versi header sama-sama 2158); cadangan bila yang resmi ditolak. */
    val PROFILE_LEGACY = HeaderProfile("okhttp/3.12.1", "a-6.10-2158", "v0a2158")

    /**
     * Profil Velum 0.1.7: satu-satunya yang terbukti menyambung di perangkat pengguna
     * (laporan pengguna, 4 Des 2026). Sengaja dipertahankan walau angka build path dan
     * header berbeda; dicoba PERTAMA, profil lain hanya cadangan bila ditolak.
     */
    val PROFILE_V017 = HeaderProfile("WARP for Android", "a-6.35-4471", "v0a2158")

    /** Urutan percobaan; profil yang terakhir diterima dicoba lebih dulu. */
    val PROFILES: List<HeaderProfile> = listOf(PROFILE_V017, PROFILE_OFFICIAL, PROFILE_LEGACY)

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

    /** Nama host endpoint WireGuard WARP yang di klien resmi tidak di-resolve lewat DNS. */
    const val ENGAGE_HOST = "engage.cloudflareclient.com"

    /** Endpoint cadangan bila registrasi tidak mengembalikan endpoint. */
    const val DEFAULT_ENDPOINT = "$ENGAGE_HOST:2408"

    /** Port WireGuard default. */
    const val WG_PORT = 2408

    /**
     * Port fallback resmi WireGuard yang didokumentasikan Cloudflare.
     * Selalu dicoba setelah port default gagal menghasilkan handshake.
     */
    val WG_FALLBACK_PORTS: List<Int> = listOf(500, 1701, 4500)

    /**
     * Kandidat anycast khusus consumer WARP (bukan Cloudflare One/Zero Trust).
     *
     * Cloudflare membedakan consumer IPv4 `162.159.192.0/24` dari ingress
     * Cloudflare One `162.159.193.0/24` dan `2606:4700:100::/48`. Registrasi Velum
     * memakai consumer WARP, sehingga rentang organisasi tidak boleh ikut diproba:
     * endpoint yang paling cepat di TCP:443 belum tentu menerima kunci consumer.
     *
     * IPv6 consumer memakai alamat yang memetakan IPv4 consumer pada 32 bit terakhir
     * (contoh `2606:4700:d0::a29f:c001` untuk `162.159.192.1`). Alamat web edge dan
     * MASQUE tidak menjadi kandidat WireGuard.
     */
    val CANDIDATES: List<String> = listOf(
        "162.159.192.1",
        "162.159.192.2",
        "162.159.192.3",
        "2606:4700:d0::a29f:c001",
        "2606:4700:d0::a29f:c002",
        "2606:4700:d0::a29f:c003"
    )

    /**
     * Kode HTTP yang berarti klien ini tidak lagi diterima layanan: mengulang
     * permintaan tidak ada gunanya, yang dibutuhkan pembaruan aplikasi.
     */
    fun isClientRejected(code: Int): Boolean =
        code == 401 || code == 403 || code == 404 || code == 410 || code == 426
}
