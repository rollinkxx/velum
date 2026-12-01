package com.rollinkxx.velum

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VelumLogRingTest {
    private var oldVerbose = true
    private lateinit var oldSink: (Int, String, String, Throwable?) -> Unit

    @Before
    fun setUp() {
        oldVerbose = VelumLog.verboseEnabled
        oldSink = VelumLog.sink
        VelumLog.verboseEnabled = false
        VelumLog.sink = { _, _, _, _ -> }
        VelumLog.installRing(200)
    }

    @After
    fun tearDown() {
        VelumLog.verboseEnabled = oldVerbose
        VelumLog.sink = oldSink
        VelumLog.installRing(200)
    }

    @Test
    fun kapasitasMembuangYangTerlama() {
        for (i in 1..201) VelumLog.w("T", "m$i")
        val lines = VelumLog.recent(200)
        assertEquals(200, lines.size)
        assertTrue(lines.first().endsWith("m2"))
        assertTrue(lines.last().endsWith("m201"))
    }

    @Test
    fun recentMengembalikanTigaTerakhirTerlamaDulu() {
        for (i in 1..5) VelumLog.w("T", "m$i")
        val pesan = VelumLog.recent(3).map { it.substringAfter(": ") }
        assertEquals(listOf("m3", "m4", "m5"), pesan)
    }

    @Test
    fun buildRilisHanyaMerekamPeringatanDanGalat() {
        VelumLog.d("T", "debug")
        VelumLog.i("T", "info")
        VelumLog.w("T", "warn")
        VelumLog.e("T", "error")

        val pesan = VelumLog.recent(10).map { it.substringAfter(": ") }
        assertEquals(listOf("warn", "error"), pesan)
    }

    @Test
    fun buildDebugMerekamSemuaLevel() {
        VelumLog.verboseEnabled = true
        VelumLog.d("T", "debug")
        VelumLog.i("T", "info")
        VelumLog.w("T", "warn")
        VelumLog.e("T", "error")
        assertEquals(4, VelumLog.recent(10).size)
    }

    @Test
    fun installRingTidakMengubahSink() {
        var terkirim = 0
        VelumLog.sink = { _, _, _, _ -> terkirim++ }
        VelumLog.installRing(10)
        VelumLog.w("T", "satu")
        assertEquals(1, terkirim)
        assertEquals(1, VelumLog.recent(10).size)
    }
}
