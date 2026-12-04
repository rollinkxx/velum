package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.ArrayDeque

class VelumAsyncConnectionTest {
    @Test
    fun primaryHandshakeSuccessCompletesOnceWithoutFallback() {
        val rig = Rig(successAttempt = "PRIMARY")
        val results = mutableListOf<Boolean>()
        rig.connection.connect(100L, onComplete = results::add)

        rig.runWorkerUntilIdle()
        rig.runScheduled()
        rig.runWorkerUntilIdle()

        assertEquals(listOf("PRIMARY"), rig.plan.established)
        assertEquals(listOf(true), results)
    }

    @Test
    fun primaryFailureAdvancesToNextAttemptWithoutBlockingWait() {
        val rig = Rig(successAttempt = "PORT:2408")
        val results = mutableListOf<Boolean>()
        rig.connection.connect(100L, onComplete = results::add)

        rig.runWorkerUntilIdle()
        rig.runScheduled() // primary handshake false → queue port stage
        rig.runWorkerUntilIdle() // process primary failure and establish fallback port
        rig.runScheduled() // port handshake true
        rig.runWorkerUntilIdle() // finalize

        assertEquals(listOf("PRIMARY", "PORT:2408"), rig.plan.established)
        assertEquals(listOf(true), results)
        assertEquals(listOf("PORT:2408"), rig.plan.promoted)
    }

    @Test
    fun exhaustingAttemptsDeliversSingleFailureAndRunsCleanup() {
        val rig = Rig(successAttempt = null)
        rig.plan.attempts = emptyList()
        val results = mutableListOf<Boolean>()
        rig.connection.connect(100L, onComplete = results::add)

        rig.runWorkerUntilIdle()
        rig.runScheduled()
        rig.runWorkerUntilIdle()

        assertEquals(listOf(false), results)
        assertEquals(1, rig.plan.cleanupCount)
        assertEquals(1, rig.plan.failed.count { it == "PRIMARY" })
    }

    @Test
    fun staleIntentCompletesFalseAndPreventsFallback() {
        val rig = Rig(successAttempt = null)
        var stale = false
        val results = mutableListOf<Boolean>()
        rig.connection.connect(100L, cancelled = { stale }, onComplete = results::add)
        rig.runWorkerUntilIdle() // start primary and schedule the watcher
        stale = true
        rig.runScheduled()
        rig.runWorkerUntilIdle()

        assertEquals(listOf(false), results)
        assertEquals(listOf("PRIMARY"), rig.plan.established)
    }

    private class Rig(successAttempt: String?) {
        val worker = ManualExecutor()
        val scheduler = ManualScheduler()
        private var now = 0L
        val plan = FakePlan(successAttempt)
        val watcher = VelumHandshakeWatcher(
            scheduler = scheduler,
            nowElapsedMs = { now },
            pollIntervalMs = 250L
        )
        val connection = VelumAsyncConnection(worker, watcher, plan)

        fun runWorkerUntilIdle() = worker.runAll()
        fun runScheduled() {
            scheduler.runNext()
            now = 500L
            if (scheduler.hasPending) scheduler.runNext()
        }
    }

    private class FakePlan(private val successAttempt: String?) : VelumAsyncConnectionPlan {
        var attempts: List<VelumConnectionAttempt> = listOf(
            VelumConnectionAttempt("PORT:2408", 100L),
            VelumConnectionAttempt("HOST:198.51.100.1", 100L)
        )
        val established = mutableListOf<String>()
        val promoted = mutableListOf<String>()
        val failed = mutableListOf<String>()
        var cleanupCount = 0

        override fun firstAttempt() = VelumConnectionAttempt("PRIMARY", 100L)
        override fun nextAttempt(failed: VelumConnectionAttempt): VelumConnectionAttempt? =
            attempts.firstOrNull { candidate -> candidate.id !in established }
        override fun establish(attempt: VelumConnectionAttempt, cancelled: () -> Boolean): Long {
            established += attempt.id
            return 0L
        }
        override fun tunnelIsUp() = true
        override fun latestHandshakeMs(): Long? = if (established.lastOrNull() == successAttempt) 1L else null
        override fun onAttemptSucceeded(attempt: VelumConnectionAttempt) { promoted += attempt.id }
        override fun onAttemptFailed(attempt: VelumConnectionAttempt) { failed += attempt.id }
        override fun cleanupAfterFailure(cancelled: () -> Boolean) { cleanupCount++ }
    }

    private class ManualExecutor : java.util.concurrent.Executor {
        private val queue = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { queue.addLast(command) }
        fun runAll() {
            var remaining = 100
            while (queue.isNotEmpty() && remaining-- > 0) queue.removeFirst().run()
            check(remaining > 0) { "worker failed to quiesce" }
        }
    }

    private class ManualScheduler : VelumHandshakeScheduler {
        private data class Task(val action: () -> Unit, var cancelled: Boolean = false)
        private val queue = ArrayDeque<Task>()
        val hasPending: Boolean get() = queue.any { !it.cancelled }
        override fun schedule(delayMs: Long, task: () -> Unit): VelumScheduledTask {
            val item = Task(task)
            queue.addLast(item)
            return VelumScheduledTask { item.cancelled = true }
        }
        fun runNext() {
            while (queue.isNotEmpty()) {
                val next = queue.removeFirst()
                if (!next.cancelled) {
                    next.action()
                    return
                }
            }
        }
    }
}
