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

    @Test
    fun splitTunnelOffTidakMenerapkanPengecualianApaPun() {
        val installedChecked = mutableListOf<String>()
        val excluded = VelumSplitTunnel.effective(
            enabled = false,
            stored = linkedSetOf("a", "b")
        ) { pkg ->
            installedChecked += pkg
            true
        }

        assertEquals(emptySet<String>(), excluded)
        assertEquals("installed tidak boleh dipanggil saat OFF", emptyList<String>(), installedChecked)
    }

    @Test
    fun splitTunnelOnHanyaMenerapkanPaketTerpasang() {
        val excluded = VelumSplitTunnel.effective(
            enabled = true,
            stored = linkedSetOf("a", "b", "c")
        ) { it != "b" }

        assertEquals(setOf("a", "c"), excluded)
    }

    @Test
    fun daftarLamaTanpaPilihanPenggunaDikarantina() {
        val stored = linkedSetOf("com.example.one", "com.example.two")

        assertEquals(stored, VelumSplitTunnel.quarantined(hasChoice = false, stored))
        assertEquals(emptySet<String>(), VelumSplitTunnel.quarantined(hasChoice = true, stored))
        assertEquals(emptySet<String>(), VelumSplitTunnel.quarantined(hasChoice = false, emptySet()))
    }

    @Test
    fun mergeSelectionMempertahankanPaketTersembunyiDanMenerapkanYangTerlihat() {
        val merged = VelumSplitTunnel.mergeSelection(
            before = setOf("hidden.keep", "visible.unchecked"),
            visible = setOf("visible.unchecked", "visible.checked"),
            checked = setOf("visible.checked")
        )

        assertEquals(setOf("hidden.keep", "visible.checked"), merged)
    }
}
