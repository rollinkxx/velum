package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VelumTunnelDnsTest {
    @Test
    fun dnsResolversAreCloudflareAndQuad9() {
        val servers = VelumTunnel.DNS.split(",").map { it.trim() }
        assertEquals(
            listOf("1.1.1.1", "1.0.0.1", "9.9.9.9", "149.112.112.112"),
            servers
        )
        // VpnIntegrationTest memakai containsAll; pastikan tetap terpenuhi.
        assertTrue(servers.containsAll(listOf("1.1.1.1", "1.0.0.1")))
    }
}
