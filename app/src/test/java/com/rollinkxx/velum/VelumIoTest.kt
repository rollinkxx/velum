package com.rollinkxx.velum

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VelumIoTest {
    @Test
    fun readUtf8Bounded_menerimaResponsDiBawahBatas() {
        assertEquals("halo", VelumIo.readUtf8Bounded(ByteArrayInputStream("halo".toByteArray()), 4))
    }

    @Test
    fun readUtf8Bounded_menolakResponsMelebihiBatas() {
        assertThrows(java.io.IOException::class.java) {
            VelumIo.readUtf8Bounded(ByteArrayInputStream("12345".toByteArray()), 4)
        }
    }

    @Test
    fun sanitizeDohCandidates_memvalidasiDedupDanMembatasi() {
        val raw = "162.159.192.1, 162.159.193.1, 162.159.192.1, 999.1.1.1, 2606:4700:d0::a29f:c001, 2606:4700:100::1"
        val result = VelumProbePolicy.sanitizeDohCandidates(raw)
        assertEquals(listOf("162.159.192.1", "2606:4700:d0::a29f:c001"), result)
        assertTrue(VelumProbePolicy.shouldInvalidateSpeed("162.159.192.1:2408", "162.159.192.1:2408"))
    }
}
