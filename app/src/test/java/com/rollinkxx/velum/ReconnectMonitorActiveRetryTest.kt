package com.rollinkxx.velum

import android.content.Context
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * D-01: penjadwalan retry baru harus membatalkan future lama sehingga hanya satu task
 * aktif. Memakai ScheduledExecutorService nyata (bukan mock).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReconnectMonitorActiveRetryTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @After
    fun tearDown() {
        ReconnectMonitor.stop(context)
    }

    @Test
    fun schedulingNewRetryCancelsPreviousAndKeepsOneActive() {
        val first = ReconnectMonitor.scheduleRetryForTest(60_000L)
        assertNotNull("future pertama harus terjadwal", first)

        val second = ReconnectMonitor.scheduleRetryForTest(60_000L)
        assertNotNull("future kedua harus terjadwal", second)

        assertTrue("future pertama harus dibatalkan", first!!.isCancelled)
        assertFalse("future kedua harus aktif", second!!.isCancelled)
        assertSame("hanya satu task aktif", second, ReconnectMonitor.activeRetryForTest())
    }
}
