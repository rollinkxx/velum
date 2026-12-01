package com.rollinkxx.velum

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BootReceiverTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before
    fun setUp() {
        TestSupport.resetAppState(context)
    }

    @Test
    fun bootWithWasUpFalseDoesNotStartTunnel() {
        val prefs = Prefs.of(context)
        prefs.wasUp = false
        BootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertFalse(prefs.wasUp)
        assertFalse(VelumTunnel.state == com.wireguard.android.backend.Tunnel.State.UP)
    }
}
