package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectMonitorRetryTest {
    @Test
    fun retryBackoffHasExactlyFiveIncreasingStages() {
        val backoff = ReconnectMonitor.BACKOFF_MS

        assertEquals(5, backoff.size)
        assertEquals(2_000L, backoff.first())
        assertEquals(60_000L, backoff.last())
        for (index in 0 until backoff.lastIndex) {
            assertTrue(backoff[index + 1] > backoff[index])
        }
    }
}
