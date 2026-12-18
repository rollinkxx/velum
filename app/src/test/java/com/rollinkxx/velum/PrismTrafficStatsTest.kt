package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PrismTrafficStatsTest {

    @Test
    fun statsReportPeakAndAverageFromRealSamples() {
        val view = PrismTrafficView(RuntimeEnvironment.getApplication())
        view.addSample(100, 10, 1_000)
        view.addSample(300, 30, 2_000)

        val stats = view.stats()

        assertEquals(2, stats.sampleCount)
        assertEquals(300, stats.peakDownload)
        assertEquals(30, stats.peakUpload)
        assertEquals(200, stats.averageDownload)
        assertEquals(20, stats.averageUpload)
    }

    @Test
    fun samplesOlderThanSixtySecondsArePruned() {
        val view = PrismTrafficView(RuntimeEnvironment.getApplication())
        view.addSample(100, 10, 1_000)
        view.addSample(300, 30, 2_000)
        view.addSample(50, 5, 70_000)

        val stats = view.stats()

        assertEquals(1, stats.sampleCount)
        assertEquals(50, stats.peakDownload)
        assertEquals(5, stats.averageUpload)
    }
}
