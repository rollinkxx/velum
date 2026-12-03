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
 * Karena header dikumpulkan sebagai satu peta ([VelumUpstream.apiHeaders]) dan dipasang
 * apa adanya oleh `VelumApi`, menguji peta ini setara dengan menguji header yang benar-
 * benar dikirim — tanpa mock HttpURLConnection dan tanpa dependensi pengujian baru.
 */
class VelumUpstreamTest {

    @Test
    fun versiKlien_mengikutiKlienResmiSaatIni() {
        // Versi usang (a-6.10-2158) pernah dipakai dan berisiko ditolak upstream.
        assertEquals("a-6.38.9-5641", VelumUpstream.CLIENT_VERSION)
    }

    @Test
    fun userAgent_identitasKlienBukanBawaanLibrary() {
        assertEquals("1.1.1.1/6.38.9-5641 (Android 16.0.0)", VelumUpstream.userAgent("16"))
    }

    @Test
    fun headerApi_berisiHeaderProfilAndroidYangDikirim() {
        val h = VelumUpstream.apiHeaders("15")
        assertEquals("1.1.1.1/6.38.9-5641 (Android 15.0.0)", h["User-Agent"])
        assertEquals("a-6.38.9-5641", h["CF-Client-Version"])
        // Profil WARP Android saat ini memakai dua header ini; Accept tidak ditambahkan.
        assertEquals(2, h.size)
        assertFalse(h.containsKey("Accept"))
    }

    @Test
    fun apiMenggunakanPersistentConnectionHeader() {
        assertEquals("Keep-Alive", VelumUpstream.API_CONNECTION)
    }

    @Test
    fun basisApi_httpsKeHostCloudflare() {
        assertEquals("v0a5641", VelumUpstream.API_VERSION)
        assertEquals("https://api.cloudflareclient.com/v0a5641", VelumUpstream.BASE)
    }

    @Test
    fun versiAndroidDinormalisasiKeTripletNumerik() {
        assertEquals("14.0.0", VelumUpstream.normalizedAndroidRelease("14"))
        assertEquals("15.0.0", VelumUpstream.normalizedAndroidRelease("15.0"))
        assertEquals("16.0.0", VelumUpstream.normalizedAndroidRelease("16.0.0"))
    }

    @Test
    fun userAgentMenggunakanVersiAndroidPerangkat() {
        assertEquals(
            "1.1.1.1/6.38.9-5641 (Android 14.0.0)",
            VelumUpstream.userAgent("14")
        )
    }

    @Test
    fun payloadRegistrasiMemakaiSchemaWARPAndroidTerkini() {
        val body = VelumApi.registrationBody(
            publicKey = "public-key",
            model = "Pixel Test",
            androidRelease = "15",
            locale = "id_ID",
            tos = "2026-12-03T00:00:00.000Z"
        )
        assertEquals("public-key", body.getString("key"))
        assertEquals("", body.getString("install_id"))
        assertEquals("", body.getString("fcm_token"))
        assertEquals("2026-12-03T00:00:00.000Z", body.getString("tos"))
        assertEquals("Pixel Test", body.getString("model"))
        assertEquals("", body.getString("serial_number"))
        assertEquals("15.0.0", body.getString("os_version"))
        assertEquals("curve25519", body.getString("key_type"))
        assertEquals("wireguard", body.getString("tunnel_type"))
        assertEquals("id_ID", body.getString("locale"))
        assertFalse(body.has("type"))
        assertFalse(body.has("warp_enabled"))
    }

    @Test
    fun kandidatAnycast_sesuaiDaftarEndpoint() {
        assertEquals(
            listOf(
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
}
