package com.rollinkxx.velum

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateDownloadTrackerTest {
    @Test
    fun stateTransitionsAreOrderedAndTerminal() {
        val tracker = UpdateDownloadTracker()
        assertEquals(UpdateDownloadState.Idle, tracker.state)

        tracker.start(-1L)
        assertEquals(UpdateDownloadState.Running(0L, -1L), tracker.state)

        tracker.progress(512L, 1024L)
        assertEquals(UpdateDownloadState.Running(512L, 1024L), tracker.state)

        tracker.verifying()
        assertEquals(UpdateDownloadState.Verifying, tracker.state)

        val file = File("/tmp/velum-test.apk")
        tracker.ready(file)
        assertEquals(UpdateDownloadState.Ready(file), tracker.state)
    }

    @Test
    fun failureAndCancellationAreTerminal() {
        val tracker = UpdateDownloadTracker()
        tracker.start(10L)
        tracker.failed(UpdateDownloadError.CHECKSUM_MISMATCH)
        assertEquals(UpdateDownloadState.Failed(UpdateDownloadError.CHECKSUM_MISMATCH), tracker.state)

        val second = UpdateDownloadTracker()
        second.start(10L)
        second.cancelled()
        assertEquals(UpdateDownloadState.Cancelled, second.state)
        assertTrue(second.state !is UpdateDownloadState.Running)
    }
}
