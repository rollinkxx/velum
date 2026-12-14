package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mengunci daftar endpoint pada rentang ingress WireGuard yang didokumentasikan
 * Cloudflare. Kandidat di luar rentang akan menang pada pengurutan RTT TCP:443
 * tetapi tidak pernah menerima handshake WireGuard.
 */
class VelumUpstreamCandidatesTest {

    private fun dalamRentang(ip: String): Boolean = when {
        VelumFormat.isIpv4(ip) -> ip.startsWith("162.159.192.") || ip.startsWith("162.159.193.")
        VelumFormat.isIpv6(ip) -> ip.startsWith("2606:4700:100:")
        else -> false
    }

    @Test
    fun semuaKandidatBeradaDiRentangIngressWireGuard() {
        assertTrue(VelumUpstream.CANDIDATES.isNotEmpty())
        VelumUpstream.CANDIDATES.forEach { ip ->
            assertTrue("di luar rentang ingress: $ip", dalamRentang(ip))
        }
    }

    @Test
    fun endpointDefaultAdalahHostRegistrasiResmi() {
        assertEquals("engage.cloudflareclient.com:2408", VelumUpstream.DEFAULT_ENDPOINT)
        assertEquals(2408, VelumUpstream.WG_PORT)
        assertEquals(listOf(500, 1701, 4500), VelumUpstream.WG_FALLBACK_PORTS)
    }

    @Test
    fun tidakAdaKandidatGanda() {
        assertEquals(VelumUpstream.CANDIDATES.size, VelumUpstream.CANDIDATES.toSet().size)
    }
}
