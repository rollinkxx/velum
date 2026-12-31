package com.rollinkxx.velum

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VelumIntentStateTest {
    @Test
    fun bumpIntentMenandaiGenerasiLamaBasiDanMenyimpanArah() {
        val first = VelumTunnel.bumpIntent(true)
        assertTrue(VelumTunnel.desiredUp)
        assertFalse(VelumTunnel.intentStale(first))

        val second = VelumTunnel.bumpIntent(false)
        assertFalse(VelumTunnel.desiredUp)
        assertTrue(VelumTunnel.intentStale(first))
        assertFalse(VelumTunnel.intentStale(second))
    }

    @Test
    fun cancelIntentMelaporkanKegagalanCommit() {
        val result = VelumTunnel.cancelIntent { false }
        assertFalse(result.persisted)
        assertFalse(VelumTunnel.desiredUp)
    }

    @Test
    fun cancelIntentMelaporkanKeberhasilanCommit() {
        val result = VelumTunnel.cancelIntent { true }
        assertTrue(result.persisted)
        assertFalse(VelumTunnel.desiredUp)
    }

    @Test
    fun syncDesiredUpTidakMenaikkanGenerasi() {
        val gen = VelumTunnel.bumpIntent(true)
        VelumTunnel.syncDesiredUp(false)
        assertFalse(VelumTunnel.desiredUp)
        assertFalse(VelumTunnel.intentStale(gen))
    }

    @Test
    fun markUpIfCurrentTidakBisaMenangSetelahNiatDibatalkan() {
        val prefs = Prefs.forTest(FakeSharedPreferences())
        val gen = VelumTunnel.bumpIntent(true)
        // Pengguna membatalkan sambungan saat operasi lama masih berjalan.
        VelumTunnel.bumpIntent(false)

        assertFalse(
            "operasi basi tidak boleh menyimpan memo UP",
            VelumTunnel.markUpIfCurrent(prefs, gen)
        )
        assertFalse("tunnel tidak boleh tercatat diniatkan UP", prefs.wasUp)
    }

    @Test
    fun clearUpIfCurrentTidakMenimpaNiatSambungYangLebihBaru() {
        val prefs = Prefs.forTest(FakeSharedPreferences())
        prefs.wasUp = true
        val genPutus = VelumTunnel.bumpIntent(false)
        // Pengguna berubah pikiran dan menyambung lagi sebelum pekerjaan putus selesai.
        VelumTunnel.bumpIntent(true)

        assertFalse(VelumTunnel.clearUpIfCurrent(prefs, genPutus))
        assertTrue("niat sambung yang lebih baru tidak boleh dihapus", prefs.wasUp)
    }
}
