package com.rollinkxx.velum

import android.content.Context
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VelumAsyncConnectionTest {
    private lateinit var worker: ExecutorService
    private lateinit var watcher: VelumHandshakeWatcher
    private lateinit var context: Context
    private lateinit var prefs: Prefs
    private lateinit var handshakeOperation: VelumHandshakeWatcher.Operation
    private lateinit var handshakeCallback: AtomicReference<(Boolean) -> Unit>
    private lateinit var awaitCalls: AtomicInteger
    private lateinit var handshakeWaits: CopyOnWriteArrayList<Long>

    @Before
    fun setUp() {
        worker = Executors.newSingleThreadExecutor()
        watcher = mockk()
        context = mockk()
        prefs = mockk(relaxed = true)
        handshakeOperation = mockk(relaxed = true)
        handshakeCallback = AtomicReference()
        awaitCalls = AtomicInteger()
        handshakeWaits = CopyOnWriteArrayList()

        VelumLog.sink = { _, _, _, _ -> }
        mockkObject(VelumTunnel, VelumEndpointFallback, EndpointProbe)
        every { prefs.manualEndpoint } returns null
        every { prefs.effectiveEndpoint } returns "primary.example:2408"
        every { prefs.workingEndpoint } returns null
        every { VelumTunnel.traffic(any()) } returns null
        every { VelumTunnel.up(any(), any(), any()) } just runs
        every { VelumTunnel.restart(any(), any(), any()) } just runs
        every { VelumEndpointFallback.rankedEndpointCandidates(any()) } returns emptyList()
        every { EndpointProbe.applyCandidate(any(), any(), any()) } returns true
        every { EndpointProbe.applyPortCandidate(any(), any(), any()) } returns true
        every { EndpointProbe.promotePendingCandidate(any()) } just runs
        every { EndpointProbe.discardPendingCandidate(any()) } just runs
        every {
            watcher.await(
                any<Context>(),
                any<Long>(),
                any<Long>(),
                any<() -> Boolean>(),
                any<(Boolean) -> Unit>()
            )
        } answers {
            // Record the per-stage budget and publish the callback before advancing
            // the counter so the test thread never observes a count without a callback.
            handshakeWaits += arg<Long>(1)
            handshakeCallback.set(arg(4))
            awaitCalls.incrementAndGet()
            handshakeOperation
        }
    }

    @After
    fun tearDown() {
        worker.shutdownNow()
        unmockkAll()
    }

    @Test
    fun primaryFailureTriesAllOfficialFallbackPortsBeforeStopping() {
        every { prefs.effectiveEndpoint } returns "162.159.192.1:2408"

        val result = AtomicReference<Boolean>()
        val completed = CountDownLatch(1)
        val connection = VelumAsyncConnection(worker, watcher)

        connection.connect(context, prefs, 1_000L) {
            result.set(it)
            completed.countDown()
        }

        awaitCalls.awaitAtLeast(1)
        handshakeCallback.get().invoke(false)
        awaitCalls.awaitAtLeast(2)
        assertEquals(7_000L, handshakeWaits[1])
        handshakeCallback.get().invoke(false)
        awaitCalls.awaitAtLeast(3)
        handshakeCallback.get().invoke(false)
        awaitCalls.awaitAtLeast(4)
        handshakeCallback.get().invoke(false)

        assertTrue(completed.await(1, TimeUnit.SECONDS))
        assertFalse(result.get())
        assertEquals(4, awaitCalls.get())
        assertEquals(listOf(1_000L, 7_000L, 7_000L, 7_000L), handshakeWaits.toList())
        verify { EndpointProbe.applyPortCandidate(prefs, "162.159.192.1", 500) }
        verify { EndpointProbe.applyPortCandidate(prefs, "162.159.192.1", 1701) }
        verify { EndpointProbe.applyPortCandidate(prefs, "162.159.192.1", 4500) }
        verify(exactly = 0) { EndpointProbe.applyCandidate(any(), any(), any()) }
    }

    @Test
    fun fallbackPortsAreAlsoTriedForEachAlternateHost() {
        every { prefs.effectiveEndpoint } returns "162.159.192.1:2408"
        every { VelumEndpointFallback.rankedEndpointCandidates(any()) } returns listOf("162.159.192.2")

        val result = AtomicReference<Boolean>()
        val completed = CountDownLatch(1)
        val connection = VelumAsyncConnection(worker, watcher)

        connection.connect(context, prefs, 1_000L) {
            result.set(it)
            completed.countDown()
        }

        // Primary host: 2408 lalu 500/1701/4500.
        awaitCalls.awaitAtLeast(1)
        repeat(4) { index ->
            handshakeCallback.get().invoke(false)
            awaitCalls.awaitAtLeast(index + 2)
        }

        // Host cadangan: 2408 lalu port fallback yang sama.
        handshakeCallback.get().invoke(false)
        awaitCalls.awaitAtLeast(6)
        handshakeCallback.get().invoke(false)
        awaitCalls.awaitAtLeast(7)
        handshakeCallback.get().invoke(false)
        awaitCalls.awaitAtLeast(8)
        handshakeCallback.get().invoke(false)

        assertTrue(completed.await(1, TimeUnit.SECONDS))
        assertFalse(result.get())
        verify { EndpointProbe.applyPortCandidate(prefs, "162.159.192.1", 500) }
        verify { EndpointProbe.applyPortCandidate(prefs, "162.159.192.1", 1701) }
        verify { EndpointProbe.applyPortCandidate(prefs, "162.159.192.1", 4500) }
        verify { EndpointProbe.applyCandidate(prefs, "162.159.192.2", "162.159.192.1") }
        verify { EndpointProbe.applyPortCandidate(prefs, "162.159.192.2", 500) }
        verify { EndpointProbe.applyPortCandidate(prefs, "162.159.192.2", 1701) }
        verify { EndpointProbe.applyPortCandidate(prefs, "162.159.192.2", 4500) }
    }

    @Test
    fun manualEndpointIsNotRewrittenOrRetriedWithAutomaticPorts() {
        every { prefs.effectiveEndpoint } returns "162.159.192.1:2408"
        every { prefs.manualEndpoint } returns "custom.example:2408"

        val result = AtomicReference<Boolean>()
        val completed = CountDownLatch(1)
        val connection = VelumAsyncConnection(worker, watcher)

        connection.connect(context, prefs, 1_000L) {
            result.set(it)
            completed.countDown()
        }

        awaitCalls.awaitAtLeast(1)
        handshakeCallback.get().invoke(false)

        assertTrue(completed.await(1, TimeUnit.SECONDS))
        assertFalse(result.get())
        verify(exactly = 0) { EndpointProbe.applyPortCandidate(any(), any(), any()) }
        verify(exactly = 0) { EndpointProbe.applyCandidate(any(), any(), any()) }
    }

    @Test
    fun primaryFailureFallsBackToRankedHostUsingFixedPort() {
        every { VelumEndpointFallback.rankedEndpointCandidates(any()) } returns listOf("198.51.100.10")

        val result = AtomicReference<Boolean>()
        val completed = CountDownLatch(1)
        val connection = VelumAsyncConnection(worker, watcher)

        connection.connect(context, prefs, 1_000L) {
            result.set(it)
            completed.countDown()
        }

        awaitCalls.awaitAtLeast(1)
        handshakeCallback.get().invoke(false)
        awaitCalls.awaitAtLeast(2)
        assertEquals(listOf(1_000L, 7_000L), handshakeWaits.toList())
        handshakeCallback.get().invoke(true)

        assertTrue(completed.await(1, TimeUnit.SECONDS))
        assertTrue(result.get())
        verify { EndpointProbe.applyCandidate(prefs, "198.51.100.10", "primary.example") }
        verify { EndpointProbe.promotePendingCandidate(prefs) }
    }

    @Test
    fun primaryFailureUsesBoundedWaitAndThenFallsBackWithLongOverallTimeout() {
        every { VelumEndpointFallback.rankedEndpointCandidates(any()) } returns listOf("198.51.100.10")

        val result = AtomicReference<Boolean>()
        val completed = CountDownLatch(1)
        val connection = VelumAsyncConnection(worker, watcher)

        connection.connect(context, prefs, 240_000L) {
            result.set(it)
            completed.countDown()
        }

        awaitCalls.awaitAtLeast(1)
        assertEquals(12_000L, handshakeWaits[0])
        handshakeCallback.get().invoke(false)
        awaitCalls.awaitAtLeast(2)
        assertEquals(listOf(12_000L, 7_000L), handshakeWaits.toList())
        handshakeCallback.get().invoke(true)

        assertTrue(completed.await(1, TimeUnit.SECONDS))
        assertTrue(result.get())
        verify { EndpointProbe.applyCandidate(prefs, "198.51.100.10", "primary.example") }
    }

    @Test
    fun staleGenerationStopsBeforeFallbackAndCompletesFalse() {
        val stale = AtomicReference(false)
        val result = AtomicReference<Boolean>()
        val completed = CountDownLatch(1)
        val connection = VelumAsyncConnection(worker, watcher)

        connection.connect(
            context = context,
            prefs = prefs,
            maxWaitMs = 1_000L,
            externallyCancelled = { stale.get() }
        ) {
            result.set(it)
            completed.countDown()
        }

        awaitCalls.awaitAtLeast(1)
        stale.set(true)
        handshakeCallback.get().invoke(false)

        assertTrue(completed.await(1, TimeUnit.SECONDS))
        assertFalse(result.get())
        verify(exactly = 1) {
            watcher.await(
                any<Context>(),
                any<Long>(),
                any<Long>(),
                any<() -> Boolean>(),
                any<(Boolean) -> Unit>()
            )
        }
        verify(exactly = 0) {
            EndpointProbe.applyCandidate(any<Prefs>(), any<String>(), any<String>())
        }
    }

    @Test
    fun cancellingOperationCancelsActiveHandshakeAndCompletesFalseOnce() {
        val completions = AtomicInteger()
        val completed = CountDownLatch(1)
        val handshakeCancelled = CountDownLatch(1)
        every { handshakeOperation.cancel() } answers { handshakeCancelled.countDown() }
        val connection = VelumAsyncConnection(worker, watcher)

        val operation = connection.connect(context, prefs, 1_000L) {
            completions.incrementAndGet()
            completed.countDown()
        }

        awaitCalls.awaitAtLeast(1)
        operation.cancel()

        assertTrue(completed.await(1, TimeUnit.SECONDS))
        // Handle publication can race with Operation.cancel(); wait for the worker
        // to install-then-cancel it before checking the mock interaction.
        assertTrue(handshakeCancelled.await(1, TimeUnit.SECONDS))
        assertTrue(operation.isCancelled)
        assertEquals(1, completions.get())
        verify { handshakeOperation.cancel() }
    }

    @Test
    fun alreadyStaleIntentStillCompletesFalseWithoutTouchingTunnel() {
        // Regresi: submit() dulu keluar diam-diam saat operasi sudah dibatalkan, sehingga
        // onComplete tak pernah dipanggil (receiver boot menggantung, klaim recovery
        // ReconnectMonitor tak dilepas, status busy controller macet).
        val result = AtomicReference<Boolean>()
        val completions = AtomicInteger()
        val completed = CountDownLatch(1)
        val connection = VelumAsyncConnection(worker, watcher)

        connection.connect(context, prefs, 1_000L, externallyCancelled = { true }) {
            result.set(it)
            completions.incrementAndGet()
            completed.countDown()
        }

        assertTrue(completed.await(1, TimeUnit.SECONDS))
        assertFalse(result.get())
        assertTrue(completions.get() == 1)
        assertTrue(awaitCalls.get() == 0)
        verify(exactly = 0) { VelumTunnel.up(any(), any(), any()) }
        verify(exactly = 0) { VelumTunnel.restart(any(), any(), any()) }
    }

    @Test
    fun primarySuccessRecordsVerifiedWorkingEndpoint() {
        val result = AtomicReference<Boolean>()
        val completed = CountDownLatch(1)
        val connection = VelumAsyncConnection(worker, watcher)

        connection.connect(context, prefs, 1_000L) {
            result.set(it)
            completed.countDown()
        }

        awaitCalls.awaitAtLeast(1)
        handshakeCallback.get().invoke(true)

        assertTrue(completed.await(1, TimeUnit.SECONDS))
        assertTrue(result.get())
        verify(exactly = 1) { VelumEndpointFallback.rememberWorkingEndpoint(prefs) }
    }


    @Test
    fun processWorkerIsDaemonAndBuildsConnection() {
        assertTrue(VelumAsync.worker.submit(Callable { Thread.currentThread().isDaemon }).get(1, TimeUnit.SECONDS))
        assertNotNull(VelumAsync.connection())
    }

    @Test
    fun rejectedWorkerStillCompletesFalseExactlyOnce() {
        // Regressi lifecycle: executor dapat ditutup saat monitor/service dihentikan.
        // Operasi yang ditolak tidak boleh meninggalkan caller menunggu completion selamanya.
        val rejectedWorker = Executors.newSingleThreadExecutor().also { it.shutdownNow() }
        val result = AtomicReference<Boolean>()
        val completions = AtomicInteger()
        val completed = CountDownLatch(1)
        val connection = VelumAsyncConnection(rejectedWorker, watcher)

        connection.connect(context, prefs, 1_000L) {
            result.set(it)
            completions.incrementAndGet()
            completed.countDown()
        }

        assertTrue(completed.await(1, TimeUnit.SECONDS))
        assertFalse(result.get())
        assertEquals(1, completions.get())
        assertEquals(0, awaitCalls.get())
        verify(exactly = 0) { VelumTunnel.up(any(), any(), any()) }
    }


    private fun AtomicInteger.awaitAtLeast(expected: Int) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1)
        while (get() < expected && System.nanoTime() < deadline) {
            Thread.yield()
        }
        assertTrue("await tidak dipanggil $expected kali", get() >= expected)
    }
}
