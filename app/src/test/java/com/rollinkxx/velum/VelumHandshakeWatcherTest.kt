package com.rollinkxx.velum

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VelumHandshakeWatcherTest {
    private lateinit var scheduler: java.util.concurrent.ScheduledExecutorService
    private lateinit var watcher: VelumHandshakeWatcher

    @Before
    fun setUp() {
        scheduler = Executors.newSingleThreadScheduledExecutor()
        watcher = VelumHandshakeWatcher(
            scheduler = scheduler,
            nowMs = { System.nanoTime() / 1_000_000L },
            pollIntervalMs = 5L
        )
    }

    @After
    fun tearDown() {
        scheduler.shutdownNow()
    }

    @Test
    fun timeoutCompletesFalseWhenHandshakeNeverBecomesFresh() {
        val probe = mockk<VelumHandshakeWatcher.HandshakeProbe>()
        every { probe.latestHandshakeMs() } returns 0L

        val result = AtomicReference<Boolean>()
        val completed = CountDownLatch(1)

        watcher.await(
            maxWaitMs = 60L,
            baselineHandshakeMs = 100L,
            probe = probe,
            onComplete = {
                result.set(it)
                completed.countDown()
            }
        )

        assertTrue("watcher tidak menyelesaikan timeout", completed.await(1, TimeUnit.SECONDS))
        assertFalse("timeout harus menghasilkan false", result.get())
        verify(atLeast = 1) { probe.latestHandshakeMs() }
    }

    @Test
    fun freshHandshakeCompletesTrueBeforeDeadline() {
        val probe = mockk<VelumHandshakeWatcher.HandshakeProbe>()
        every { probe.latestHandshakeMs() } returns null andThen 101L

        val result = AtomicReference<Boolean>()
        val completed = CountDownLatch(1)

        watcher.await(
            maxWaitMs = 1_000L,
            baselineHandshakeMs = 100L,
            probe = probe,
            onComplete = {
                result.set(it)
                completed.countDown()
            }
        )

        assertTrue("watcher tidak mendeteksi handshake baru", completed.await(1, TimeUnit.SECONDS))
        assertTrue("handshake baru harus menghasilkan true", result.get())
        verify(atLeast = 2) { probe.latestHandshakeMs() }
    }

    @Test
    fun backwardClockJumpAcceptsNewHandshakeNearCurrentEpoch() {
        val local = VelumHandshakeWatcher(
            scheduler = scheduler,
            nowMs = { System.nanoTime() / 1_000_000L },
            nowEpochMs = { 500_000L },
            pollIntervalMs = 5L
        )
        val probe = mockk<VelumHandshakeWatcher.HandshakeProbe>()
        every { probe.latestHandshakeMs() } returns 500_100L

        val result = AtomicReference<Boolean>()
        val completed = CountDownLatch(1)
        local.await(
            maxWaitMs = 1_000L,
            baselineHandshakeMs = 1_000_000L,
            probe = probe,
            onComplete = {
                result.set(it)
                completed.countDown()
            }
        )

        assertTrue("handshake setelah jam mundur harus diterima", completed.await(1, TimeUnit.SECONDS))
        assertTrue(result.get())
    }

    @Test
    fun backwardClockJumpRejectsStaleBaseline() {
        val local = VelumHandshakeWatcher(
            scheduler = scheduler,
            nowMs = { System.nanoTime() / 1_000_000L },
            nowEpochMs = { 500_000L },
            pollIntervalMs = 5L
        )
        val probe = mockk<VelumHandshakeWatcher.HandshakeProbe>()
        every { probe.latestHandshakeMs() } returns 1_000_000L

        val result = AtomicReference<Boolean>()
        val completed = CountDownLatch(1)
        local.await(
            maxWaitMs = 80L,
            baselineHandshakeMs = 1_000_000L,
            probe = probe,
            onComplete = {
                result.set(it)
                completed.countDown()
            }
        )

        assertTrue("watcher harus selesai timeout", completed.await(1, TimeUnit.SECONDS))
        assertFalse("handshake basi tidak boleh diterima", result.get())
    }

    @Test
    fun cancelPreventsCompletionCallback() {
        val probe = mockk<VelumHandshakeWatcher.HandshakeProbe>()
        every { probe.latestHandshakeMs() } returns 0L
        val completed = CountDownLatch(1)

        val operation = watcher.await(
            maxWaitMs = 500L,
            baselineHandshakeMs = 100L,
            probe = probe,
            onComplete = { completed.countDown() }
        )

        operation.cancel()

        assertFalse(
            "cancel harus mencegah callback completion",
            completed.await(150, TimeUnit.MILLISECONDS)
        )
        assertTrue(operation.isCancelled)
    }

    @Test
    fun productionWatcherIsSharedPerProcess() {
        // Regresi kebocoran thread: setiap production() dulu membuat scheduler baru yang
        // tidak pernah di-shutdown (satu thread per sambung/ubin/boot).
        assertSame(VelumHandshakeWatcher.production(), VelumHandshakeWatcher.production())
    }
}
