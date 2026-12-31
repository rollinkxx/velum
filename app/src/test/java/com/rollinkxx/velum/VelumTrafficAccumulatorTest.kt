package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class VelumTrafficAccumulatorTest {

    @Test
    fun sessionTotalsAndRatesUseCounterDeltas() {
        val counter = VelumTrafficAccumulator()
        counter.begin(1_000L, 2_000L, 0L)
        val reading = counter.sample(3_000L, 5_000L, 2_000L)!!
        assertEquals(2_000L, reading.rxTotalBytes)
        assertEquals(3_000L, reading.txTotalBytes)
        assertEquals(1_000L, reading.rxBytesPerSecond)
        assertEquals(1_500L, reading.txBytesPerSecond)
    }


    @Test
    fun sessionPeakUsesWholeSession() {
        val counter = VelumTrafficAccumulator()
        counter.begin(0L, 0L, 0L)
        counter.sample(1_000L, 2_000L, 1_000L)
        val reading = counter.sample(3_000L, 4_000L, 3_000L)!!

        assertEquals(1_000L, reading.peakRxBytesPerSecond)
        assertEquals(2_000L, reading.peakTxBytesPerSecond)
    }

    @Test
    fun sessionPeakDoesNotDropWhenCurrentRateFalls() {
        val counter = VelumTrafficAccumulator()
        counter.begin(0L, 0L, 0L)
        counter.sample(4_000L, 4_000L, 1_000L)
        val reading = counter.sample(4_100L, 4_100L, 2_000L)!!

        assertEquals(4_000L, reading.peakRxBytesPerSecond)
        assertEquals(4_000L, reading.peakTxBytesPerSecond)
        assertEquals(100L, reading.rxBytesPerSecond)
    }

    @Test
    fun newSessionResetsSessionPeak() {
        val counter = VelumTrafficAccumulator()
        counter.begin(0L, 0L, 0L)
        counter.sample(9_000L, 9_000L, 1_000L)
        counter.begin(0L, 0L, 2_000L)
        val reading = counter.sample(100L, 100L, 3_000L)!!

        assertEquals(100L, reading.peakRxBytesPerSecond)
        assertEquals(100L, reading.peakTxBytesPerSecond)
    }


    @Test
    fun idleIntervalsKeepPeak() {
        val counter = VelumTrafficAccumulator()
        counter.begin(0L, 0L, 0L)
        counter.sample(1_000L, 2_000L, 1_000L)
        val reading = counter.sample(1_000L, 2_000L, 2_000L)!!

        assertEquals(0L, reading.rxBytesPerSecond)
        assertEquals(0L, reading.txBytesPerSecond)
        assertEquals(1_000L, reading.peakRxBytesPerSecond)
        assertEquals(2_000L, reading.peakTxBytesPerSecond)
    }

    @Test
    fun newSessionResetsTotals() {
        val counter = VelumTrafficAccumulator()
        counter.begin(100L, 200L, 0L)
        counter.sample(500L, 700L, 1_000L)
        counter.begin(900L, 1_100L, 2_000L)
        val reading = counter.sample(1_000L, 1_300L, 3_000L)!!
        assertEquals(100L, reading.rxTotalBytes)
        assertEquals(200L, reading.txTotalBytes)
    }

    @Test
    fun counterResetDoesNotProduceNegativeTotalsOrRates() {
        val counter = VelumTrafficAccumulator()
        counter.begin(1_000L, 1_000L, 0L)
        counter.sample(2_000L, 2_000L, 1_000L)
        val reading = counter.sample(50L, 80L, 2_000L)!!
        assertEquals(1_000L, reading.rxTotalBytes)
        assertEquals(1_000L, reading.txTotalBytes)
        assertEquals(0L, reading.rxBytesPerSecond)
        assertEquals(0L, reading.txBytesPerSecond)
    }

    @Test
    fun unavailableCountersAreNotPresentedAsZeroTraffic() {
        val counter = VelumTrafficAccumulator()
        counter.begin(-1L, -1L, 0L)
        assertNull(counter.sample(-1L, -1L, 1_000L))
        val recovered = counter.sample(100L, 200L, 2_000L)!!
        assertEquals(0L, recovered.rxTotalBytes)
        assertEquals(0L, recovered.txTotalBytes)
    }

    @Test
    fun counterRestartDoesNotReduceTotalsAndNextDeltaContinues() {
        val counter = VelumTrafficAccumulator()
        counter.begin(1_000L, 1_000L, 0L)
        counter.sample(2_000L, 2_000L, 1_000L)

        val reset = counter.sample(50L, 80L, 2_000L)!!
        assertEquals(1_000L, reset.rxTotalBytes)
        assertEquals(1_000L, reset.txTotalBytes)
        assertEquals(0L, reset.rxBytesPerSecond)
        assertEquals(0L, reset.txBytesPerSecond)

        val resumed = counter.sample(150L, 280L, 3_000L)!!
        assertEquals(1_100L, resumed.rxTotalBytes)
        assertEquals(1_200L, resumed.txTotalBytes)
        assertEquals(100L, resumed.rxBytesPerSecond)
        assertEquals(200L, resumed.txBytesPerSecond)
    }

    @Test
    fun processSessionBeginDoesNotResetWhileTunnelRemainsUp() {
        VelumTrafficSession.end()
        try {
            VelumTrafficSession.begin(100L, 200L, 0L)
            VelumTrafficSession.update(500L, 800L, 1_000L)
            val beforeRecreation = VelumTrafficSession.snapshot().reading

            // Pemanggilan begin dari Activity baru tidak boleh mereset sesi yang masih aktif.
            VelumTrafficSession.begin(0L, 0L, 2_000L)
            val afterRecreation = VelumTrafficSession.snapshot().reading

            assertEquals(400L, beforeRecreation.rxTotalBytes)
            assertEquals(600L, beforeRecreation.txTotalBytes)
            assertEquals(beforeRecreation.rxTotalBytes, afterRecreation.rxTotalBytes)
            assertEquals(beforeRecreation.txTotalBytes, afterRecreation.txTotalBytes)
        } finally {
            VelumTrafficSession.end()
        }
    }

    @Test
    fun suppressingFirstRateAfterResumeStillAddsSessionBytes() {
        val counter = VelumTrafficAccumulator()
        counter.begin(100L, 200L, 0L)
        val reading = counter.sample(1_100L, 2_200L, 60_000L, suppressRate = true)!!

        assertEquals(1_000L, reading.rxTotalBytes)
        assertEquals(2_000L, reading.txTotalBytes)
        assertEquals(0L, reading.rxBytesPerSecond)
        assertEquals(0L, reading.txBytesPerSecond)
    }


    // N-01 membalik semantik lama (TELEMETRY-006: sampel tersupresi ikut menaikkan Puncak).
    // Alasan: Puncak kini hanya boleh berasal dari jendela laju yang sah, karena sampel
    // tersupresi menandai interval yang pemanggilnya sendiri tidak percaya (mis. jarak
    // setelah resume atau sampel terakhir sebelum DOWN). Motif lama -- menjaga Rata-rata
    // <= Puncak -- tidak berlaku lagi sejak metrik Rata-rata dihapus di v1.0.40.
    @Test
    fun suppressedGapTidakMenaikkanPuncak() {
        val counter = VelumTrafficAccumulator()
        counter.begin(0L, 0L, 0L)
        counter.sample(1_000L, 1_000L, 1_000L)

        val reading = counter.sample(101_000L, 101_000L, 11_000L, suppressRate = true)!!

        assertEquals(0L, reading.rxBytesPerSecond)
        assertEquals(0L, reading.txBytesPerSecond)
        assertEquals(1_000L, reading.peakRxBytesPerSecond)
        assertEquals(1_000L, reading.peakTxBytesPerSecond)
        // Byte sampel tersupresi tetap masuk total sesi (1.000 + 100.000).
        assertEquals(101_000L, reading.rxTotalBytes)
        assertEquals(101_000L, reading.txTotalBytes)
    }

    @Test
    fun suppressedOnlyTransferTidakMenaikkanPuncak() {
        val counter = VelumTrafficAccumulator()
        counter.begin(0L, 0L, 0L)

        val reading = counter.sample(50_000L, 50_000L, 10_000L, suppressRate = true)!!

        assertEquals(50_000L, reading.rxTotalBytes)
        assertEquals(50_000L, reading.txTotalBytes)
        assertEquals(0L, reading.peakRxBytesPerSecond)
        assertEquals(0L, reading.peakTxBytesPerSecond)
    }

    @Test
    fun recoveringAfterUnavailableSampleCountsBytesButSuppressesSpike() {
        val session = VelumTrafficSession
        session.end()
        try {
            session.begin(100L, 200L, 0L)
            session.update(200L, 300L, 1_000L)
            session.unavailable()

            session.update(900L, 1_000L, 2_000L)
            val recovered = session.snapshot()

            assertEquals(800L, recovered.reading.rxTotalBytes)
            assertEquals(800L, recovered.reading.txTotalBytes)
            assertEquals(0L, recovered.reading.rxBytesPerSecond)
            assertEquals(0L, recovered.reading.txBytesPerSecond)

            // Sampel tersupresi tidak memindahkan baseline laju (N-01), jadi laju
            // berikutnya memakai jendela penuh sejak sampel sah terakhir di t=1.000:
            // 800 byte / 2.000 ms dan 900 byte / 2.000 ms.
            session.update(1_000L, 1_200L, 3_000L)
            val normal = session.snapshot()
            assertEquals(900L, normal.reading.rxTotalBytes)
            assertEquals(1_000L, normal.reading.txTotalBytes)
            assertEquals(400L, normal.reading.rxBytesPerSecond)
            assertEquals(450L, normal.reading.txBytesPerSecond)
        } finally {
            session.end()
        }
    }

    @Test
    fun failedDisconnectKeepsSessionAndSuccessfulDisconnectEndsIt() {
        val session = VelumTrafficSession
        session.end()
        try {
            session.begin(10L, 20L, 0L)
            session.update(40L, 70L, 1_000L)
            val beforeFailure = session.snapshot().reading

            session.finishDisconnect(success = false)
            assertTrue(session.snapshot().active)
            session.update(60L, 100L, 2_000L)
            val afterFailure = session.snapshot()
            assertEquals(50L, afterFailure.reading.rxTotalBytes)
            assertEquals(80L, afterFailure.reading.txTotalBytes)

            session.finishDisconnect(success = true)
            val afterSuccess = session.snapshot()
            assertFalse(afterSuccess.active)
            assertEquals(50L, afterSuccess.reading.rxTotalBytes)
            assertEquals(80L, afterSuccess.reading.txTotalBytes)
            assertEquals(30L, beforeFailure.rxTotalBytes)
        } finally {
            session.end()
        }
    }

    // N-01: Puncak hanya boleh berasal dari jendela laju yang representatif.

    @Test
    fun sampelSatuMilidetikTidakMenaikkanPuncak() {
        val akumulator = VelumTrafficAccumulator()
        akumulator.begin(-1L, -1L, 1_000L)
        akumulator.sample(0L, 0L, 1_000L)
        val pendek = akumulator.sample(10_240L, 0L, 1_001L)!!

        assertEquals(10_240L, pendek.rxTotalBytes)
        assertEquals(0L, pendek.rxBytesPerSecond)
        assertEquals(0L, pendek.peakRxBytesPerSecond)

        val normal = akumulator.sample(30_720L, 0L, 2_000L)!!
        assertEquals(30_720L, normal.rxBytesPerSecond)
        assertEquals(30_720L, normal.peakRxBytesPerSecond)
    }

    @Test
    fun sampelTersupresiTidakMenaikkanPuncak() {
        val akumulator = VelumTrafficAccumulator()
        akumulator.begin(0L, 0L, 0L)
        val awal = akumulator.sample(1_000L, 2_000L, 1_000L)!!
        assertEquals(1_000L, awal.peakRxBytesPerSecond)
        assertEquals(2_000L, awal.peakTxBytesPerSecond)

        val tersupresi = akumulator.sample(51_000L, 102_000L, 2_000L, suppressRate = true)!!

        assertEquals(0L, tersupresi.rxBytesPerSecond)
        assertEquals(0L, tersupresi.txBytesPerSecond)
        assertEquals(1_000L, tersupresi.peakRxBytesPerSecond)
        assertEquals(2_000L, tersupresi.peakTxBytesPerSecond)
        assertEquals(51_000L, tersupresi.rxTotalBytes)
        assertEquals(102_000L, tersupresi.txTotalBytes)
    }

    @Test
    fun sampelPendekDanTersupresiTetapMenambahTotalDanLajuBerikutnya() {
        val akumulator = VelumTrafficAccumulator()
        akumulator.begin(0L, 0L, 0L)
        val pendek = akumulator.sample(100L, 200L, 1L)!!
        assertEquals(100L, pendek.rxTotalBytes)
        assertEquals(200L, pendek.txTotalBytes)

        val tersupresi = akumulator.sample(400L, 700L, 2_000L, suppressRate = true)!!
        assertEquals(400L, tersupresi.rxTotalBytes)
        assertEquals(700L, tersupresi.txTotalBytes)

        // 1.000 byte sejak baseline laju (t=0) atas 3.000 ms: byte sampel pendek dan
        // tersupresi ikut terhitung, bukan hilang dari laju sampel berikutnya.
        val normal = akumulator.sample(1_000L, 1_500L, 3_000L)!!
        assertEquals(1_000L, normal.rxTotalBytes)
        assertEquals(1_500L, normal.txTotalBytes)
        assertEquals(333L, normal.rxBytesPerSecond)
        assertEquals(500L, normal.txBytesPerSecond)
        assertEquals(333L, normal.peakRxBytesPerSecond)
        assertEquals(500L, normal.peakTxBytesPerSecond)
    }

    @Test
    fun lajuSetelahSampelPendekMemakaiJendelaPenuh() {
        val akumulator = VelumTrafficAccumulator()
        akumulator.begin(0L, 0L, 0L)
        akumulator.sample(500L, 500L, 1_000L)

        val pendek = akumulator.sample(8_500L, 8_500L, 1_100L)!!
        assertEquals(0L, pendek.rxBytesPerSecond)
        assertEquals(500L, pendek.peakRxBytesPerSecond)

        // 16.500 byte sejak baseline laju (t=1.000) atas 1.000 ms, bukan 8.000 byte/100 ms.
        val berikut = akumulator.sample(17_000L, 17_000L, 2_000L)!!
        assertEquals(16_500L, berikut.rxBytesPerSecond)
        assertEquals(16_500L, berikut.peakRxBytesPerSecond)
    }

    @Test
    fun puncakTetapMencatatPuncakNyataPadaSampelNormal() {
        val akumulator = VelumTrafficAccumulator()
        akumulator.begin(0L, 0L, 0L)
        akumulator.sample(5_000L, 3_000L, 1_000L)
        val puncak = akumulator.sample(6_000L, 7_000L, 2_000L)!!

        assertEquals(1_000L, puncak.rxBytesPerSecond)
        assertEquals(4_000L, puncak.txBytesPerSecond)
        assertEquals(5_000L, puncak.peakRxBytesPerSecond)
        assertEquals(4_000L, puncak.peakTxBytesPerSecond)
    }

    @Test
    fun snapshotDanEndMempertahankanPuncakSahDanSesiBaruMereset() {
        val akumulator = VelumTrafficAccumulator()
        akumulator.begin(-1L, -1L, 0L)
        akumulator.sample(0L, 0L, 0L)
        akumulator.sample(4_000L, 4_000L, 1_000L)
        akumulator.sample(504_000L, 504_000L, 1_001L)

        val sebelumAkhir = akumulator.snapshot()
        assertEquals(504_000L, sebelumAkhir.rxTotalBytes)
        assertEquals(504_000L, sebelumAkhir.txTotalBytes)
        assertEquals(4_000L, sebelumAkhir.peakRxBytesPerSecond)
        assertEquals(4_000L, sebelumAkhir.peakTxBytesPerSecond)
        assertEquals(0L, sebelumAkhir.rxBytesPerSecond)

        akumulator.end()
        val setelahAkhir = akumulator.snapshot()
        assertEquals(504_000L, setelahAkhir.rxTotalBytes)
        assertEquals(4_000L, setelahAkhir.peakRxBytesPerSecond)
        assertNull(akumulator.sample(1_000_000L, 1_000_000L, 2_000L))

        akumulator.begin(0L, 0L, 3_000L)
        val sesiBaru = akumulator.sample(1_000L, 1_000L, 4_000L)!!
        assertEquals(1_000L, sesiBaru.rxTotalBytes)
        assertEquals(1_000L, sesiBaru.peakRxBytesPerSecond)
        assertEquals(1_000L, sesiBaru.peakTxBytesPerSecond)
    }

}
