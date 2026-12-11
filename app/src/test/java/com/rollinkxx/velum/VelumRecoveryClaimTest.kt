package com.rollinkxx.velum

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VelumRecoveryClaimTest {
    @Test
    fun onlyOneConcurrentNetworkCallbackCanClaimRecovery() {
        val claim = VelumRecoveryClaim()
        val contenders = 24
        val ready = CountDownLatch(contenders)
        val start = CountDownLatch(1)
        val winners = AtomicInteger(0)
        val executor = Executors.newFixedThreadPool(contenders)

        try {
            val futures = (0 until contenders).map {
                executor.submit {
                    ready.countDown()
                    check(start.await(5, TimeUnit.SECONDS)) { "start gate timed out" }
                    if (claim.tryClaim()) winners.incrementAndGet()
                }
            }
            assertTrue("not all contenders became ready", ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            futures.forEach { it.get(5, TimeUnit.SECONDS) }
            assertEquals("exactly one recovery owner must win", 1, winners.get())
            assertFalse("second recovery owner must be rejected", claim.tryClaim())
            claim.release()
            assertTrue("released claim must be reusable", claim.tryClaim())
        } finally {
            start.countDown()
            executor.shutdownNow()
        }
    }
}
