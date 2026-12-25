package com.rollinkxx.velum

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.assertEquals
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
        val winningToken = AtomicLong(0L)
        val executor = Executors.newFixedThreadPool(contenders)

        try {
            val futures = (0 until contenders).map {
                executor.submit {
                    ready.countDown()
                    check(start.await(5, TimeUnit.SECONDS)) { "start gate timed out" }
                    val token = claim.tryClaim()
                    if (token != 0L) {
                        winners.incrementAndGet()
                        winningToken.set(token)
                    }
                }
            }
            assertTrue("not all contenders became ready", ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            futures.forEach { it.get(5, TimeUnit.SECONDS) }
            assertEquals("exactly one recovery owner must win", 1, winners.get())
            assertEquals("second recovery owner must be rejected", 0L, claim.tryClaim())
            claim.release(winningToken.get())
            assertTrue("released claim must be reusable", claim.tryClaim() != 0L)
        } finally {
            start.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun staleTokenCannotReleaseNewOwner() {
        val claim = VelumRecoveryClaim()
        val first = claim.tryClaim()
        assertTrue(first != 0L)
        claim.release(first)

        val second = claim.tryClaim()
        assertTrue(second != 0L)
        claim.release(first) // token lama harus diabaikan
        assertEquals(0L, claim.tryClaim())

        claim.release(second)
        assertTrue(claim.tryClaim() != 0L)
    }
}
