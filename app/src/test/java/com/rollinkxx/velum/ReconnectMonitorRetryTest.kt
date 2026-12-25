package com.rollinkxx.velum

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class ReconnectMonitorRetryTest {
    private val originalRandom = ReconnectMonitor.random

    @After
    fun restoreRandom() {
        ReconnectMonitor.random = originalRandom
    }

    @Test
    fun retryBackoffHasSevenIncreasingStages() {
        val backoff = ReconnectMonitor.BACKOFF_MS

        assertEquals(7, backoff.size)
        assertEquals(2_000L, backoff.first())
        assertEquals(300_000L, backoff.last())
        for (index in 0 until backoff.lastIndex) {
            assertTrue(backoff[index + 1] > backoff[index])
        }
    }

    @Test
    fun slowRetryIntervalIsFiveMinutes() {
        assertEquals(300_000L, ReconnectMonitor.SLOW_RETRY_MS)
    }

    @Test
    fun jitterStaysWithinTwentyPercentBounds() {
        ReconnectMonitor.random = Random(42L)
        for (base in ReconnectMonitor.BACKOFF_MS) {
            repeat(50) {
                val value = ReconnectMonitor.jittered(base)
                assertTrue(
                    "jitter $value di luar +-20% dari $base",
                    value >= (base * 0.8).toLong() && value <= (base * 1.2).toLong()
                )
            }
        }
    }

    @Test
    fun jitterExtremesAreBounded() {
        ReconnectMonitor.random = object : Random() {
            override fun nextDouble(): Double = 0.0
        }
        assertEquals((2_000L * 0.8).toLong(), ReconnectMonitor.jittered(2_000L))

        ReconnectMonitor.random = object : Random() {
            override fun nextDouble(): Double = 1.0
        }
        assertEquals((2_000L * 1.2).toLong(), ReconnectMonitor.jittered(2_000L))
    }
}
