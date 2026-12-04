package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VelumHandshakeWatcherTest {
    @Test
    fun acceptsOnlyHandshakeNewerThanBaseline() {
        val rig = Rig()
        val results = mutableListOf<Boolean>()
        rig.watcher.await(
            maxWaitMs = 1_000L,
            baselineHandshakeMs = 100L,
            tunnelIsUp = { true },
            latestHandshakeMs = { 101L },
            onComplete = results::add
        )

        rig.scheduler.runNext()

        assertEquals(listOf(true), results)
        assertEquals(0, rig.scheduler.pendingCount)
    }

    @Test
    fun staleHandshakeDoesNotSucceedAndDeadlineCompletesFalse() {
        val rig = Rig()
        val results = mutableListOf<Boolean>()
        rig.watcher.await(
            maxWaitMs = 500L,
            baselineHandshakeMs = 100L,
            tunnelIsUp = { true },
            latestHandshakeMs = { 100L },
            onComplete = results::add
        )

        rig.scheduler.runNext() // first check at elapsed 0
        assertTrue(results.isEmpty())
        rig.clock = 250L
        rig.scheduler.runNext()
        rig.clock = 500L
        rig.scheduler.runNext()

        assertEquals(listOf(false), results)
        assertEquals(0, rig.scheduler.pendingCount)
    }

    @Test
    fun cancellationIsIdempotentAndSuppressesLateCallback() {
        val rig = Rig()
        val results = mutableListOf<Boolean>()
        val operation = rig.watcher.await(
            maxWaitMs = 1_000L,
            baselineHandshakeMs = 0L,
            tunnelIsUp = { true },
            latestHandshakeMs = { 10L },
            onComplete = results::add
        )

        operation.cancel()
        operation.cancel()
        rig.scheduler.runAll()

        assertTrue(results.isEmpty())
        assertEquals(0, rig.scheduler.pendingCount)
    }

    @Test
    fun callerCancellationCompletesFalseExactlyOnce() {
        val rig = Rig()
        var cancelled = true
        val results = mutableListOf<Boolean>()
        rig.watcher.await(
            maxWaitMs = 1_000L,
            baselineHandshakeMs = 0L,
            tunnelIsUp = { true },
            latestHandshakeMs = { null },
            cancelled = { cancelled },
            onComplete = results::add
        )

        rig.scheduler.runNext()
        cancelled = false
        rig.scheduler.runAll()

        assertEquals(listOf(false), results)
    }

    @Test
    fun downTunnelCompletesFalseWithoutPollingAgain() {
        val rig = Rig()
        val results = mutableListOf<Boolean>()
        rig.watcher.await(
            maxWaitMs = 1_000L,
            baselineHandshakeMs = 0L,
            tunnelIsUp = { false },
            latestHandshakeMs = { null },
            onComplete = results::add
        )

        rig.scheduler.runNext()

        assertEquals(listOf(false), results)
        assertFalse(rig.scheduler.hasPending)
    }

    private class Rig {
        var clock = 0L
        val scheduler = ManualScheduler()
        val watcher = VelumHandshakeWatcher(
            scheduler = scheduler,
            nowElapsedMs = { clock },
            pollIntervalMs = 250L
        )
    }

    private class ManualScheduler : VelumHandshakeScheduler {
        private data class Entry(val delayMs: Long, val action: () -> Unit, var cancelled: Boolean = false)
        private val entries = mutableListOf<Entry>()

        val pendingCount: Int get() = entries.count { !it.cancelled }
        val hasPending: Boolean get() = pendingCount > 0

        override fun schedule(delayMs: Long, task: () -> Unit): VelumScheduledTask {
            val entry = Entry(delayMs, task)
            entries += entry
            return VelumScheduledTask { entry.cancelled = true }
        }

        fun runNext() {
            val index = entries.indexOfFirst { !it.cancelled }
            if (index < 0) return
            val entry = entries.removeAt(index)
            if (!entry.cancelled) entry.action()
        }

        fun runAll() {
            var remaining = 100
            while (hasPending && remaining-- > 0) runNext()
            check(remaining > 0) { "scheduler failed to quiesce" }
        }
    }
}
