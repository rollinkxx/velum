package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VelumPortFallbackTest {
    @Test
    fun ipv4_tigaPortFallback() {
        assertEquals(
            listOf("162.159.192.1:500", "162.159.192.1:1701", "162.159.192.1:4500"),
            VelumPortFallback.candidates("162.159.192.1")
        )
    }

    @Test
    fun ipv6_dibungkusKurungSiku() {
        assertEquals(
            listOf(
                "[2606:4700:100::1]:500",
                "[2606:4700:100::1]:1701",
                "[2606:4700:100::1]:4500"
            ),
            VelumPortFallback.candidates("2606:4700:100::1")
        )
    }

    @Test
    fun domain_tetapDidukung() {
        assertEquals(
            listOf(
                "engage.cloudflareclient.com:500",
                "engage.cloudflareclient.com:1701",
                "engage.cloudflareclient.com:4500"
            ),
            VelumPortFallback.candidates("engage.cloudflareclient.com")
        )
    }

    @Test
    fun hostTidakSah_daftarKosong() {
        assertTrue(VelumPortFallback.candidates("").isEmpty())
        assertTrue(VelumPortFallback.candidates("bukan host").isEmpty())
    }

    @Test
    fun hostFor_domainDiganti_ipv4Anycast_bebasDns() {
        val anycast = listOf("2606:4700:100::1", "162.159.192.1", "162.159.193.1")
        assertEquals(
            "162.159.192.1",
            VelumPortFallback.hostFor("engage.cloudflareclient.com", anycast)
        )
    }

    @Test
    fun hostFor_ipv4TidakDiubah_ipv6DiganttiIpv4() {
        assertEquals("188.114.97.1", VelumPortFallback.hostFor("188.114.97.1", listOf("162.159.192.1")))
        assertEquals(
            "162.159.192.1",
            VelumPortFallback.hostFor("2606:4700:100::2", listOf("162.159.192.1"))
        )
    }

    @Test
    fun hostFor_tanpaIpv4_hostAsalDipertahankan() {
        assertEquals(
            "engage.cloudflareclient.com",
            VelumPortFallback.hostFor("engage.cloudflareclient.com", listOf("2606:4700:100::1"))
        )
    }
}
