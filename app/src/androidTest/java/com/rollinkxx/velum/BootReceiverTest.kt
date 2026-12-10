package com.rollinkxx.velum

import android.content.Intent
import android.net.VpnService
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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

    @After
    fun restoreVpnConsent() {
        TestSupport.grantVpnConsent(context)
    }

    @Test
    fun bootWithMissingVpnConsentRecordsNoVpnWithoutStartingRecovery() {
        val prefs = Prefs.of(context)
        prefs.privateKey = "test-private-key"
        prefs.addressV4 = "10.0.0.2"
        prefs.peerPublicKey = "test-peer-key"
        prefs.endpoint = "wg.example.test:2408"
        prefs.wasUp = true

        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("appops set ${context.packageName} ACTIVATE_VPN ignore")
            .close()
        assertNotNull("test requires VPN consent to be revoked", VpnService.prepare(context))

        BootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        val record = VelumDiagnostics.decodeBoot(prefs.bootRecord)
        assertNotNull(record)
        assertEquals(VelumDiagnostics.BOOT_NO_VPN, record?.outcome)
        assertTrue(prefs.wasUp)
        assertFalse(VelumTunnel.state == com.wireguard.android.backend.Tunnel.State.UP)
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
