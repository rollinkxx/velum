package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uji [VelumAddress] dan penerapannya pada kandidat DoH. */
class VelumAddressTest {

    @Test
    fun alamatPublik_diterima() {
        listOf(
            "1.1.1.1", "162.159.192.1", "188.114.96.1", "172.15.0.1", "172.32.0.1",
            "100.63.0.1", "2606:4700:100::1", "2001:4860:4860::8888"
        ).forEach { assertTrue("harus global: $it", VelumAddress.isGloballyRoutable(it)) }
    }

    @Test
    fun alamatNonPublik_ditolak() {
        listOf(
            "0.0.0.0", "10.0.0.1", "100.64.0.1", "127.0.0.1", "169.254.0.1", "172.16.0.1",
            "172.31.255.255", "192.168.0.1", "192.0.2.1", "198.18.0.1", "198.51.100.1",
            "203.0.113.1", "224.0.0.1", "240.0.0.1", "255.255.255.255", "::", "::1",
            "fe80::1", "fc00::1", "ff02::1", "2001:db8::1", "::ffff:1.2.3.4", "bukan-ip", ""
        ).forEach { assertFalse("harus ditolak: $it", VelumAddress.isGloballyRoutable(it)) }
    }

    @Test
    fun alamatInterfaceTunnel_yangLayak() {
        listOf("172.16.0.2", "10.0.0.1", "162.159.192.1", "100.64.0.1").forEach {
            assertTrue("harus layak sebagai alamat interface: $it", VelumAddress.isUsableTunnelAddress(it))
        }
        listOf("0.0.0.0", "127.0.0.1", "255.255.255.255", "bukan-ip", "", "::1").forEach {
            assertFalse("harus ditolak sebagai alamat interface: $it", VelumAddress.isUsableTunnelAddress(it))
        }
    }

    @Test
    fun parseDoh_membuangAlamatNonGlobal() {
        val json = "{\"Answer\":[" +
            "{\"type\":1,\"data\":\"127.0.0.1\"}," +
            "{\"type\":1,\"data\":\"10.0.0.1\"}," +
            "{\"type\":1,\"data\":\"162.159.192.7\"}," +
            "{\"type\":28,\"data\":\"::1\"}," +
            "{\"type\":28,\"data\":\"2606:4700:100::1\"}]}"
        assertEquals(listOf("162.159.192.7", "2606:4700:100::1"), VelumDoh.parseAddresses(json))
    }

    @Test
    fun sanitizeDoh_membuangAlamatNonGlobal() {
        assertEquals(
            listOf("162.159.192.1", "2606:4700:d0::a29f:c001"),
            VelumProbePolicy.sanitizeDohCandidates("127.0.0.1, 10.0.0.1, 162.159.192.1, 162.159.193.1, 2606:4700:100::1, 2606:4700:d0::a29f:c001, ::1, fe80::1")
        )
    }
}
