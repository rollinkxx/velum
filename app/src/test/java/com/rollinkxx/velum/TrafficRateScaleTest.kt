package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Test

/** Kontrak sumbu grafik: satuan adaptif tetap berbasis byte/detik. */
class TrafficRateScaleTest {

    @Test
    fun trafikKecilTetapMemakaiBytePerDetik() {
        val scale = TrafficRateScale.fromPeakBytesPerSecond(400L)

        assertEquals("B/s", scale.unit)
        assertEquals(200.0, scale.step, 0.0)
        assertEquals(600.0, scale.maxBytesPerSecond, 0.0)
        assertEquals("200 B/s", scale.labelAt(1))
        assertEquals("600 B/s", scale.labelAt(3))
    }

    @Test
    fun puncakDekatSatuKibDipromosikanAgarSumbuTidakMenjadiEmpatDigit() {
        val scale = TrafficRateScale.fromPeakBytesPerSecond(800L)

        assertEquals("KB/s", scale.unit)
        assertEquals(0.5, scale.step, 0.000001)
        assertEquals(1.5 * 1024.0, scale.maxBytesPerSecond, 0.000001)
        assertEquals("0,5 KB/s", scale.labelAt(1))
        assertEquals("1,5 KB/s", scale.labelAt(3))
    }

    @Test
    fun trafikMenengahDanBesarMemakaiMegaDanGigaBytePerDetik() {
        val mega = TrafficRateScale.fromPeakBytesPerSecond(1_572_864L)
        val giga = TrafficRateScale.fromPeakBytesPerSecond(1_073_741_824L)

        assertEquals("MB/s", mega.unit)
        assertEquals("1,5 MB/s", mega.labelAt(3))
        assertEquals("GB/s", giga.unit)
        assertEquals("1,5 GB/s", giga.labelAt(3))
    }

    @Test
    fun nolDanNilaiNegatifTidakMenghasilkanSumbuNegatif() {
        val zero = TrafficRateScale.fromPeakBytesPerSecond(0L)
        val negative = TrafficRateScale.fromPeakBytesPerSecond(-100L)

        assertEquals("B/s", zero.unit)
        assertEquals("0 B/s", zero.labelAt(0))
        assertEquals("3 B/s", zero.labelAt(3))
        assertEquals(zero.maxBytesPerSecond, negative.maxBytesPerSecond, 0.0)
    }
}
