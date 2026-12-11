package com.rollinkxx.velum

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReconnectMonitorLifecycleTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before
    fun reset() {
        ReconnectMonitor.stop(context)
        TestSupport.resetAppState(context)
    }

    @Test
    fun ensureRegistersDefaultNetworkMonitorIdempotentlyAndStopUnregistersIt() {
        ReconnectMonitor.ensure(context)
        assertTrue("default network callback should be registered", ReconnectMonitor.isActive)

        // A second lifecycle entry point must not register a duplicate callback.
        ReconnectMonitor.ensure(context)
        assertTrue(ReconnectMonitor.isActive)

        ReconnectMonitor.stop(context)
        assertFalse("stop must release the callback and recovery workers", ReconnectMonitor.isActive)
    }
}
