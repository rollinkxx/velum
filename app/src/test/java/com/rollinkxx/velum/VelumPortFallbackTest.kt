package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VelumPortFallbackTest {

    @Test
    fun usesOnlyOfficialWireGuardFallbackPorts() {
        assertEquals(listOf(500, 1701, 4500), VelumPortFallback.ports)
    }

    @Test
    fun buildsIpv4FallbackEndpoints() {
        assertEquals(
            listOf("162.159.192.1:500", "162.159.192.1:1701", "162.159.192.1:4500"),
            VelumPortFallback.endpointsFor("162.159.192.1")
        )
    }

    @Test
    fun bracketsIpv6IngressAddress() {
        assertEquals(
            "[2606:4700:d0::a29f:c001]:500",
            VelumPortFallback.endpointFor("2606:4700:d0::a29f:c001", 500)
        )
    }

    @Test
    fun rejectsCloudflareOneIngressForConsumerRegistration() {
        assertNull(VelumPortFallback.endpointFor("162.159.193.1", 500))
        assertNull(VelumPortFallback.endpointFor("2606:4700:100::1", 500))
    }

    @Test
    fun rejectsNonIngressHostAndUnsupportedPort() {
        assertNull(VelumPortFallback.endpointFor("192.0.2.1", 500))
        assertNull(VelumPortFallback.endpointFor("162.159.192.1", 443))
    }

    @Test
    fun endpointPolicyPreservesOnlySupportedFallbackPorts() {
        assertEquals("162.159.192.1:500", VelumProbePolicy.forceWireGuardPort("162.159.192.1:500"))
        assertEquals("162.159.192.1:2408", VelumProbePolicy.forceWireGuardPort("162.159.192.1:444"))
    }
}
