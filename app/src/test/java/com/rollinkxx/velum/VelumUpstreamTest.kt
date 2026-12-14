package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Menjaga kontrak header dengan upstream Cloudflare WARP.
 *
 * Header adalah satu-satunya hal yang membuat upstream mengenali klien ini: versi yang
 * terlalu tua dijawab HTTP 426/403 dan aplikasi tidak bisa registrasi sama sekali.
 * Karena header dikumpulkan sebagai satu peta ([VelumUpstream.API_HEADERS]) dan dipasang
 * apa adanya oleh `VelumApi`, menguji peta ini setara dengan menguji header yang benar-
 * benar dikirim — tanpa mock HttpURLConnection dan tanpa dependensi pengujian baru.
 */
class VelumUpstreamTest {

    @Test
    fun versiKlien_mengikutiKlienResmiSaatIni() {
        // Nilai dari klien resmi hasil dekompilasi (ClientVersionHeaderInjector).
        assertEquals("a-6.32-3837", VelumUpstream.CLIENT_VERSION)
    }

    @Test
    fun userAgent_samaDenganKlienResmi() {
        // Klien resmi tidak menyetel UA sendiri: bawaan OkHttp 3.12.1.
        assertEquals("okhttp/3.12.1", VelumUpstream.USER_AGENT)
    }

    @Test
    fun headerApi_berisiTigaHeaderYangDikirim() {
        val h = VelumUpstream.API_HEADERS
        assertEquals("okhttp/3.12.1", h["User-Agent"])
        assertEquals("a-6.32-3837", h["CF-Client-Version"])
        assertEquals("application/json", h["Accept"])
        // Lebih dari tiga header berarti ada yang menyelipkan nilai tanpa pembaruan uji.
        assertEquals(3, h.size)
    }

    @Test
    fun basisApi_httpsKeHostCloudflare() {
        assertEquals("https://api.cloudflareclient.com/v0a3837", VelumUpstream.BASE)
    }

    @Test
    fun kandidatAnycast_sesuaiDaftarEndpoint() {
        // Hanya rentang ingress WireGuard yang didokumentasikan Cloudflare. Alamat di
        // luar rentang (mis. tepi web 188.114.96.0/22) menang pada RTT TCP:443 tetapi
        // tidak pernah menerima handshake WireGuard.
        assertEquals(
            listOf(
                "162.159.192.1",
                "162.159.193.1",
                "2606:4700:100::1",
                "2606:4700:100::2",
                "2606:4700:100::3"
            ),
            VelumUpstream.CANDIDATES
        )
    }

    @Test
    fun kandidatAnycast_tidakMemakaiMasqueAtauZeroTrust() {
        val terlarang = listOf(
            "162.159.197.",
            "162.159.137.105",
            "162.159.138.105",
            "162.159.36.1",
            "162.159.46.1"
        )
        for (host in VelumUpstream.CANDIDATES) {
            assertFalse("$host bukan kandidat WireGuard Velum", terlarang.any(host::startsWith))
        }
    }

    @Test
    fun endpointDefault_danPortWireGuard() {
        assertEquals("engage.cloudflareclient.com:2408", VelumUpstream.DEFAULT_ENDPOINT)
        assertEquals(2408, VelumUpstream.WG_PORT)
        assertEquals(listOf(500, 1701, 4500), VelumUpstream.WG_FALLBACK_PORTS)
    }

    @Test
    fun penolakanKlien_limaKodeDikenali() {
        for (kode in intArrayOf(401, 403, 404, 410, 426)) {
            assertTrue("HTTP $kode harus dianggap penolakan klien", VelumUpstream.isClientRejected(kode))
        }
    }

    @Test
    fun penolakanKlien_kodeLainTidakSalahTuduh() {
        // 400/408/429 = salah bentuk/timeout/membatasi laju: masih layak ditangani sebagai
        // masalah jaringan; 5xx = salah server. Hanya 5 kode di atas yang berarti
        // "klien ini tidak diterima lagi".
        for (kode in intArrayOf(200, 204, 301, 400, 408, 418, 429, 500, 502, 503)) {
            assertFalse("HTTP $kode bukan penolakan klien", VelumUpstream.isClientRejected(kode))
        }
    }

    @Test
    fun kandidatAnycast_semuaLiteralIpTanpaPort() {
        assertTrue(VelumUpstream.CANDIDATES.isNotEmpty())
        for (host in VelumUpstream.CANDIDATES) {
            assertTrue("$host harus literal IP", VelumFormat.isIpLiteral(host))
            assertFalse("$host tidak boleh berport", host.endsWith(":2408"))
        }
    }

    @Test
    fun kandidatIpv6_mengikutiIngressResmi() {
        assertTrue(VelumUpstream.CANDIDATES.any { it.startsWith("2606:4700:100:") })
    }

    @Test
    fun portFallback_resmiCloudflare() {
        assertEquals(listOf(500, 1701, 4500), VelumUpstream.WG_FALLBACK_PORTS)
        assertEquals(2408, VelumUpstream.WG_PORT)
    }

    @Test
    fun profil_tigaProfilDenganUrutanTetap() {
        assertEquals(
            listOf(
                // Profil Velum 0.1.7 (terbukti menyambung di perangkat pengguna): selalu pertama.
                VelumUpstream.HeaderProfile("WARP for Android", "a-6.35-4471", "v0a2158"),
                VelumUpstream.HeaderProfile("okhttp/3.12.1", "a-6.32-3837", "v0a3837"),
                VelumUpstream.HeaderProfile("okhttp/3.12.1", "a-6.10-2158", "v0a2158")
            ),
            VelumUpstream.PROFILES
        )
        assertEquals(VelumUpstream.API_HEADERS, VelumUpstream.PROFILE_OFFICIAL.headers)
    }

    @Test
    fun profil_angkaBuildPathSamaDenganHeader() {
        // Klien resmi selalu mengirim path /v0a{build} dan header a-{versi}-{build} dengan
        // build yang sama; kombinasi yang tidak sama tidak pernah dikirim klien aslinya.
        // Profil 0.1.7 dikecualikan: sengaja dipertahankan persis seperti yang terbukti jalan.
        for (p in VelumUpstream.PROFILES.filter { it != VelumUpstream.PROFILE_V017 }) {
            val buildHeader = p.clientVersion.substringAfterLast('-')
            assertEquals("path ${p.apiVersion} harus cocok dengan ${p.clientVersion}", "v0a$buildHeader", p.apiVersion)
            assertEquals("https://api.cloudflareclient.com/${p.apiVersion}", p.base)
        }
    }

    @Test
    fun profil_hanyaPenolakanTertentuYangDiulang() {
        for (kode in intArrayOf(403, 410, 426)) {
            assertTrue(VelumUpstream.isProfileRetryable(kode, authenticated = true))
            assertTrue(VelumUpstream.isProfileRetryable(kode, authenticated = false))
        }
        assertTrue(VelumUpstream.isProfileRetryable(401, authenticated = false))
        assertFalse("401 bertoken = token tidak sah", VelumUpstream.isProfileRetryable(401, authenticated = true))
        assertFalse(VelumUpstream.isProfileRetryable(404, authenticated = true))
        assertFalse(VelumUpstream.isProfileRetryable(429, authenticated = false))
        assertFalse(VelumUpstream.isProfileRetryable(500, authenticated = false))
    }

    @Test
    fun withProfiles_pindahProfilBilaDitolak_danMencatatYangDiterima() {
        val dicoba = mutableListOf<String>()
        var diterima = -1
        val hasil = VelumUpstream.withProfiles(authenticated = false, onAccepted = { diterima = it }) { p ->
            dicoba += p.clientVersion
            if (p == VelumUpstream.PROFILE_V017) throw VelumApi.HttpError(403, "HTTP 403")
            "ok"
        }
        assertEquals("ok", hasil)
        assertEquals(listOf("a-6.35-4471", "a-6.32-3837"), dicoba)
        assertEquals(1, diterima)
    }

    @Test
    fun withProfiles_mulaiDariProfilPilihan() {
        val dicoba = mutableListOf<String>()
        VelumUpstream.withProfiles(authenticated = false, start = 2) { p -> dicoba += p.clientVersion; "ok" }
        assertEquals(listOf("a-6.10-2158"), dicoba)
    }

    @Test
    fun withProfiles_semuaDitolak_melemparPenolakanTerakhir() {
        var n = 0
        try {
            VelumUpstream.withProfiles<String>(authenticated = false) { throw VelumApi.HttpError(426, "HTTP ${400 + ++n}") }
            org.junit.Assert.fail("harus melempar")
        } catch (e: VelumApi.HttpError) {
            assertEquals(3, n)
            assertEquals(426, e.code)
        }
    }

    @Test
    fun withProfiles_kegagalanLain_tidakMemindahProfil() {
        var n = 0
        try {
            VelumUpstream.withProfiles<String>(authenticated = false) { n++; throw java.io.IOException("HTTP 500") }
            org.junit.Assert.fail("harus melempar")
        } catch (e: java.io.IOException) {
            assertEquals(1, n)
        }
        var m = 0
        try {
            VelumUpstream.withProfiles<String>(authenticated = true) { m++; throw VelumApi.HttpError(401, "HTTP 401") }
            org.junit.Assert.fail("harus melempar")
        } catch (e: VelumApi.HttpError) {
            assertEquals(1, m)
        }
    }

    @Test
    fun batasHandshakeKandidat_memberiRuangSatuPengirimanUlang() {
        // REKEY_TIMEOUT WireGuard = 5 dtk; batas harus lebih besar agar retransmit sempat terlihat.
        assertTrue(VelumEndpointFallback.VERIFIED_HANDSHAKE_WAIT_MS > 5_000L)
    }
}
