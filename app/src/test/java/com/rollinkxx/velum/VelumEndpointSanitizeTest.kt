package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Endpoint tersimpan dari versi lama bisa berupa tepi web Cloudflare (mis.
 * `188.114.96.1:2408`) yang tidak pernah menerima handshake WireGuard. Nilai itu
 * harus dibuang, bukan dipertahankan melewati pembaruan aplikasi.
 */
class VelumEndpointSanitizeTest {

    @Test
    fun hostIngressResmiDiterima() {
        assertTrue(VelumProbePolicy.isWarpIngressHost("162.159.192.1"))
        assertTrue(VelumProbePolicy.isWarpIngressHost("162.159.192.3"))
        assertTrue(VelumProbePolicy.isWarpIngressHost("2606:4700:d0::a29f:c001"))
        assertTrue(VelumProbePolicy.isWarpIngressHost("engage.cloudflareclient.com"))
        assertTrue(VelumProbePolicy.isWarpIngressHost("[2606:4700:d0::a29f:c002]"))
        assertFalse(VelumProbePolicy.isWarpIngressHost("162.159.193.1"))
        assertFalse(VelumProbePolicy.isWarpIngressHost("2606:4700:100::1"))
    }

    @Test
    fun hostDiLuarIngressDitolak() {
        assertFalse(VelumProbePolicy.isWarpIngressHost("188.114.96.1"))
        assertFalse(VelumProbePolicy.isWarpIngressHost("162.159.195.1"))
        assertFalse(VelumProbePolicy.isWarpIngressHost("2606:4700:d0::a29f:c101"))
        assertFalse(VelumProbePolicy.isWarpIngressHost("1.1.1.1"))
        assertFalse(VelumProbePolicy.isWarpIngressHost(""))
    }

    @Test
    fun endpointTersimpanDiLuarIngressDibuang() {
        assertNull(VelumProbePolicy.allowedStoredEndpoint("188.114.96.1:2408"))
        assertNull(VelumProbePolicy.allowedStoredEndpoint("162.159.193.1:2408"))
        assertNull(VelumProbePolicy.allowedStoredEndpoint("[2606:4700:100::1]:2408"))
        assertNull(VelumProbePolicy.allowedStoredEndpoint("[2606:4700:d0::a29f:c101]:2408"))
        assertNull(VelumProbePolicy.allowedStoredEndpoint(""))
        assertNull(VelumProbePolicy.allowedStoredEndpoint(null))
    }

    @Test
    fun endpointTersimpanIngressDipertahankan() {
        assertEquals(
            "162.159.192.1:2408",
            VelumProbePolicy.allowedStoredEndpoint("162.159.192.1:2408")
        )
        assertEquals(
            "[2606:4700:d0::a29f:c001]:2408",
            VelumProbePolicy.allowedStoredEndpoint("[2606:4700:d0::a29f:c001]:2408")
        )
        assertEquals(
            "engage.cloudflareclient.com:2408",
            VelumProbePolicy.allowedStoredEndpoint("engage.cloudflareclient.com:2408")
        )
    }

    @Test
    fun endpointManualLamaDiLuarIngressDibuangSaatSanitasi() {
        val prefs = Prefs.forTest(FakeSharedPreferences()).apply {
            manualEndpoint = "162.159.193.1:2408"
        }
        assertTrue(EndpointProbe.sanitizeStoredEndpoints(prefs))
        assertNull(prefs.manualEndpoint)
    }

    @Test
    fun endpointManualIngressDipertahankanSaatSanitasi() {
        val prefs = Prefs.forTest(FakeSharedPreferences()).apply {
            manualEndpoint = "162.159.192.2:2408"
        }
        EndpointProbe.sanitizeStoredEndpoints(prefs)
        assertEquals("162.159.192.2:2408", prefs.manualEndpoint)
    }
}
