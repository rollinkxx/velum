package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pengujian validasi respons registrasi. Lapisan ini yang mencegah registrasi
 * "sukses" berdata kosong — kegagalan terburuk karena pengguna hanya melihat
 * aplikasi tidak bisa menyambung tanpa sebab yang jelas.
 */
class VelumRegistrationTest {

    private val peerKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="

    // Catatan: raw string Kotlin ("""…""") tidak memproses escape \", jadi JSON
    // dirangkai dengan string biasa.
    private fun jsonLengkap(
        host: String = "engage.cloudflareclient.com:2408",
        v6: String? = "2606:4700:110:8c7a:1c8:d6d1:8a1b:df9f"
    ): String = "{\"id\":\"dev-123\",\"token\":\"tok-abc\"," +
        "\"config\":{\"interface\":{\"addresses\":{\"v4\":\"172.16.0.2\"" +
        (if (v6 == null) "" else ",\"v6\":\"$v6\"") +
        "}},\"peers\":[{\"public_key\":\"$peerKey\",\"endpoint\":{\"host\":\"$host\"}}]}}"

    @Test
    fun responsLengkap_terparse() {
        val r = VelumRegistration.parse(jsonLengkap())
        assertEquals("dev-123", r.id)
        assertEquals("tok-abc", r.token)
        assertEquals("172.16.0.2", r.addressV4)
        assertEquals("2606:4700:110:8c7a:1c8:d6d1:8a1b:df9f", r.addressV6)
        assertEquals(peerKey, r.peerPublicKey)
        assertEquals("engage.cloudflareclient.com:2408", r.endpoint)
    }

    @Test
    fun tanpaV6_addressV6Null() {
        assertNull(VelumRegistration.parse(jsonLengkap(v6 = null)).addressV6)
    }

    @Test
    fun endpointKosong_memakaiCadangan() {
        assertEquals(
            VelumUpstream.DEFAULT_ENDPOINT,
            VelumRegistration.parse(jsonLengkap(host = "")).endpoint
        )
    }

    @Test
    fun hostTanpaPort_dilengkapiPortWireGuard() {
        assertEquals(
            "162.159.192.1:2408",
            VelumRegistration.parse(jsonLengkap(host = "162.159.192.1")).endpoint
        )
    }

    @Test
    fun hostBerport_dibiarkanUtuh() {
        assertEquals(
            "188.114.97.1:2408",
            VelumRegistration.parse(jsonLengkap(host = "188.114.97.1:2408")).endpoint
        )
    }

    @Test
    fun tanpaObjekEndpoint_memakaiCadangan() {
        val json = """{"id":"a","token":"b",
            "config":{"interface":{"addresses":{"v4":"172.16.0.2"}},
            "peers":[{"public_key":"$peerKey"}]}}"""
        assertEquals(VelumUpstream.DEFAULT_ENDPOINT, VelumRegistration.parse(json).endpoint)
    }

    @Test
    fun normalisasiEndpoint_ipv6DalamKurungSiku() {
        assertEquals("[fd00::1]:2408", VelumRegistration.normalizeEndpoint("[fd00::1]"))
        assertEquals("[fd00::1]:2408", VelumRegistration.normalizeEndpoint("[fd00::1]:2408"))
        assertEquals("[fd00::1]:2408", VelumRegistration.normalizeEndpoint("fd00::1"))
        assertEquals("1.2.3.4:2408", VelumRegistration.normalizeEndpoint("1.2.3.4"))
        assertEquals("host:2408", VelumRegistration.normalizeEndpoint("  host  "))
    }

    @Test(expected = VelumRegistration.BadResponse::class)
    fun tokenKosong_ditolak() {
        VelumRegistration.parse(jsonLengkap().replace("\"token\":\"tok-abc\"", "\"token\":\"\""))
    }

    @Test(expected = VelumRegistration.BadResponse::class)
    fun tanpaConfig_ditolak() {
        VelumRegistration.parse("""{"id":"a","token":"b"}""")
    }

    @Test(expected = VelumRegistration.BadResponse::class)
    fun tanpaPeer_ditolak() {
        VelumRegistration.parse(
            """{"id":"a","token":"b",
                "config":{"interface":{"addresses":{"v4":"172.16.0.2"}},"peers":[]}}"""
        )
    }

    @Test(expected = VelumRegistration.BadResponse::class)
    fun tanpaAlamatV4_ditolak() {
        VelumRegistration.parse(
            """{"id":"a","token":"b",
                "config":{"interface":{"addresses":{}},
                "peers":[{"public_key":"$peerKey","endpoint":{"host":"h:2408"}}]}}"""
        )
    }

    @Test(expected = VelumRegistration.BadResponse::class)
    fun alamatV4TidakSah_ditolak() {
        VelumRegistration.parse(jsonLengkap().replace("172.16.0.2", "bukan-ip"))
    }

    @Test(expected = VelumRegistration.BadResponse::class)
    fun alamatV4Loopback_ditolak() {
        VelumRegistration.parse(jsonLengkap().replace("172.16.0.2", "127.0.0.1"))
    }

    @Test(expected = VelumRegistration.BadResponse::class)
    fun alamatV4TidakTentu_ditolak() {
        VelumRegistration.parse(jsonLengkap().replace("172.16.0.2", "0.0.0.0"))
    }

    @Test(expected = VelumRegistration.BadResponse::class)
    fun publicKeyUnicodeLetter_ditolak() {
        // Huruf non-ASCII lolos `Char.isLetterOrDigit()` tetapi bukan Base64 sah.
        VelumRegistration.parse(jsonLengkap().replace(peerKey, "é".repeat(43) + "="))
    }

    @Test(expected = VelumRegistration.BadResponse::class)
    fun publicKeyTanpaPadding_ditolak() {
        VelumRegistration.parse(jsonLengkap().replace(peerKey, "A".repeat(44)))
    }

    @Test(expected = VelumRegistration.BadResponse::class)
    fun alamatV6TidakSah_ditolak() {
        VelumRegistration.parse(jsonLengkap(v6 = "bukan-ipv6"))
    }

    @Test(expected = VelumRegistration.BadResponse::class)
    fun publicKeyTidakSah_ditolak() {
        VelumRegistration.parse(jsonLengkap().replace(peerKey, "pendek"))
    }

    @Test
    fun bukanJson_pesanKesalahannyaJelas() {
        val e = runCatching { VelumRegistration.parse("<html>") }.exceptionOrNull()
        assertTrue("harus BadResponse, dapat: $e", e is VelumRegistration.BadResponse)
        assertTrue(e!!.message!!.contains("respons bukan JSON"))
    }

    @Test
    fun bodyRegistrasi_mengikutiBentukKlienResmi() {
        val b = VelumRegistration.buildRequestBody(
            publicKey = "kunci-publik", tos = "2026-12-04T00:00:00.000Z",
            serial = "serial-1", osVersion = "14", model = "Pixel"
        )
        // Field yang dikirim RegistrationRequest klien resmi.
        for (k in listOf("key", "install_id", "fcm_token", "tos", "model", "serial_number", "os_version", "locale")) {
            assertTrue("field $k harus ada", b.has(k))
        }
        assertEquals("kunci-publik", b.getString("key"))
        assertEquals("", b.getString("install_id"))
        assertEquals("", b.getString("fcm_token"))
        assertEquals("14", b.getString("os_version"))
        assertEquals("Pixel", b.getString("model"))
    }

    @Test
    fun bodyRegistrasi_osVersionDanModelKosong_tidakDikirimKosong() {
        val b = VelumRegistration.buildRequestBody("k", "t", "s", osVersion = null, model = " ")
        assertFalse(b.has("os_version"))
        assertEquals("Android", b.getString("model"))
    }

    @Test
    fun endpoint_memakaiIpV4DariRespons_bukanDomain() {
        assertEquals(
            "162.159.192.1:2408",
            VelumRegistration.pickEndpoint("162.159.192.1:0", "engage.cloudflareclient.com:2408")
        )
        assertEquals("162.159.192.1:2408", VelumRegistration.pickEndpoint("162.159.192.1", null))
    }

    @Test
    fun endpoint_v4TidakSahAtauPrivat_jatuhKeHost() {
        for (bad in listOf(null, "", "bukan-ip:0", "10.0.0.1:0", "192.168.1.1:0", "127.0.0.1:0")) {
            assertEquals(
                "engage.cloudflareclient.com:2408",
                VelumRegistration.pickEndpoint(bad, "engage.cloudflareclient.com:2408")
            )
        }
    }

    @Test
    fun parse_endpointV4DipakaiBilaAda() {
        val json = "{\"id\":\"d\",\"token\":\"t\",\"config\":{\"interface\":{\"addresses\":{\"v4\":\"172.16.0.2\"}}," +
            "\"peers\":[{\"public_key\":\"$peerKey\",\"endpoint\":{\"v4\":\"162.159.192.1:0\"," +
            "\"v6\":\"[2606:4700:d0::a29f:c001]:0\",\"host\":\"engage.cloudflareclient.com:2408\"}}]}}"
        assertEquals("162.159.192.1:2408", VelumRegistration.parse(json).endpoint)
    }
}
