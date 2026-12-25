package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cabang ingress consumer WARP (IPv6) dan pembentukan endpoint kecepatan. */
class VelumProbePolicyIngressTest {
    @Test
    fun isWarpIngressHostIpv6ConsumerForms() {
        assertTrue(VelumProbePolicy.isWarpIngressHost("2606:4700:d0:0:0:0:a29f:c001"))
        assertTrue(VelumProbePolicy.isWarpIngressHost("2606:4700:d0::a29f:c0ff"))
        assertFalse(VelumProbePolicy.isWarpIngressHost("::a29f:c001"))
        assertFalse(VelumProbePolicy.isWarpIngressHost("2606:4700:d0::"))
        assertFalse(VelumProbePolicy.isWarpIngressHost("2606:4700:d0::a29f:c100"))
        assertFalse(VelumProbePolicy.isWarpIngressHost(""))
        assertFalse(VelumProbePolicy.isWarpIngressHost("example.com"))
    }

    @Test
    fun speedEndpointForBuildsHostPort() {
        assertEquals("162.159.192.1:2408", VelumProbePolicy.speedEndpointFor("162.159.192.1", null))
        assertEquals(
            "[2606:4700:d0::a29f:c001]:2408",
            VelumProbePolicy.speedEndpointFor("2606:4700:d0::a29f:c001", null)
        )
        assertNull(VelumProbePolicy.speedEndpointFor("162.159.192.1", "162.159.192.1"))
        assertNull(VelumProbePolicy.speedEndpointFor("example.com", null))
        assertNull(VelumProbePolicy.speedEndpointFor("162.159.193.1", null))
    }
}
