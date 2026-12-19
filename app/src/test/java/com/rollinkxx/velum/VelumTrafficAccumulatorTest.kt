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
    fun sessionPeakAndAverageUseWholeSession() {
        val counter = VelumTrafficAccumulator()
        counter.begin(0L, 0L, 0L)
        counter.sample(1_000L, 2_000L, 1_000L)
        val reading = counter.sample(3_000L, 4_000L, 3_000L)!!

        assertEquals(1_000L, reading.peakRxBytesPerSecond)
        assertEquals(2_000L, reading.peakTxBytesPerSecond)
        assertEquals(1_000L, reading.averageRxBytesPerSecond)
        assertEquals(1_333L, reading.averageTxBytesPerSecond)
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
        assertEquals(2_050L, reading.averageRxBytesPerSecond)
    }

    @Test
    fun newSessionResetsSessionPeakAndAverage() {
        val counter = VelumTrafficAccumulator()
        counter.begin(0L, 0L, 0L)
        counter.sample(9_000L, 9_000L, 1_000L)
        counter.begin(0L, 0L, 2_000L)
        val reading = counter.sample(100L, 100L, 3_000L)!!

        assertEquals(100L, reading.peakRxBytesPerSecond)
        assertEquals(100L, reading.peakTxBytesPerSecond)
        assertEquals(100L, reading.averageRxBytesPerSecond)
        assertEquals(100L, reading.averageTxBytesPerSecond)
    }


    @Test
    fun idleIntervalsDoNotDiluteActiveAverage() {
        val counter = VelumTrafficAccumulator()
        counter.begin(0L, 0L, 0L)
        counter.sample(1_000L, 2_000L, 1_000L)
        val reading = counter.sample(1_000L, 2_000L, 2_000L)!!

        assertEquals(0L, reading.rxBytesPerSecond)
        assertEquals(0L, reading.txBytesPerSecond)
        assertEquals(1_000L, reading.averageRxBytesPerSecond)
        assertEquals(2_000L, reading.averageTxBytesPerSecond)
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


    @Test
    fun suppressedGapKeepsAverageAtOrBelowPeak() {
        val counter = VelumTrafficAccumulator()
        counter.begin(0L, 0L, 0L)
        counter.sample(1_000L, 1_000L, 1_000L)

        val reading = counter.sample(101_000L, 101_000L, 11_000L, suppressRate = true)!!

        assertEquals(0L, reading.rxBytesPerSecond)
        assertEquals(0L, reading.txBytesPerSecond)
        assertEquals(10_000L, reading.peakRxBytesPerSecond)
        assertEquals(10_000L, reading.peakTxBytesPerSecond)
        assertTrue(reading.averageRxBytesPerSecond <= reading.peakRxBytesPerSecond)
        assertTrue(reading.averageTxBytesPerSecond <= reading.peakTxBytesPerSecond)
    }

    @Test
    fun suppressedOnlyTransferProducesConsistentAverage() {
        val counter = VelumTrafficAccumulator()
        counter.begin(0L, 0L, 0L)

        val reading = counter.sample(50_000L, 50_000L, 10_000L, suppressRate = true)!!

        assertEquals(50_000L, reading.rxTotalBytes)
        assertEquals(5_000L, reading.peakRxBytesPerSecond)
        assertEquals(5_000L, reading.averageRxBytesPerSecond)
        assertTrue(reading.averageRxBytesPerSecond <= reading.peakRxBytesPerSecond)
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

            session.update(1_000L, 1_200L, 3_000L)
            val normal = session.snapshot()
            assertEquals(900L, normal.reading.rxTotalBytes)
            assertEquals(1_000L, normal.reading.txTotalBytes)
            assertEquals(100L, normal.reading.rxBytesPerSecond)
            assertEquals(200L, normal.reading.txBytesPerSecond)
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

}
