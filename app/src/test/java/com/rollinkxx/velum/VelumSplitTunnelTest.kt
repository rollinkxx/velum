package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Test

class VelumSplitTunnelTest {
    @Test
    fun paketYangSudahTidakTerpasangDibuang() {
        val kept = VelumSplitTunnel.retained(linkedSetOf("a", "b", "c")) { it != "b" }
        assertEquals(setOf("a", "c"), kept)
    }

    @Test
    fun daftarKosongTetapKosong() {
        assertEquals(emptySet<String>(), VelumSplitTunnel.retained(emptySet()) { true })
    }

    @Test
    fun paketTerpasangDipertahankanTanpaMengubahUrutan() {
        val kept = VelumSplitTunnel.retained(linkedSetOf("x", "y")) { true }
        assertEquals(listOf("x", "y"), kept.toList())
    }
}
