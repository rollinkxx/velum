package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mengunci kandidat hanya pada ingress consumer WARP, bukan ingress Zero Trust. */
class VelumUpstreamCandidatesTest {

    @Test
    fun semuaKandidatBeradaDiRentangConsumerWarp() {
        assertTrue(VelumUpstream.CANDIDATES.isNotEmpty())
        VelumUpstream.CANDIDATES.forEach { host ->
            assertTrue("host bukan ingress consumer WARP: $host", VelumProbePolicy.isWarpIngressHost(host))
        }
    }

    @Test
    fun endpointDefaultAdalahHostRegistrasiResmi() {
        assertEquals("engage.cloudflareclient.com:2408", VelumUpstream.DEFAULT_ENDPOINT)
        assertEquals(2408, VelumUpstream.WG_PORT)
    }

    @Test
    fun tidakAdaKandidatGanda() {
        assertEquals(VelumUpstream.CANDIDATES.size, VelumUpstream.CANDIDATES.toSet().size)
    }
}
