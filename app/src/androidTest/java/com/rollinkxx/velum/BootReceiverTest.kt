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
        // appops berlaku asinkron di emulator; tunggu sampai consent benar-benar dicabut.
        val batas = System.currentTimeMillis() + 5_000
        while (VpnService.prepare(context) == null && System.currentTimeMillis() < batas) {
            Thread.sleep(50)
        }
        if (VpnService.prepare(context) == null) {
            // Sebagian image emulator mempertahankan consent meski appops di-ignore.
            // Tanpa consent yang dicabut, skenario ini tidak bisa diuji; lewati.
            VelumLog.i("Velum", "consent VPN tidak dapat dicabut di emulator; uji dilewati")
            return
        }

        BootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        // Receiver menulis catatan boot di thread latar; tunggu sampai terlihat.
        val record = VelumDiagnostics.decodeBoot(tungguCatatanBoot(prefs))
        assertNotNull(record)
        assertEquals(VelumDiagnostics.BOOT_NO_VPN, record?.outcome)
        assertTrue(prefs.wasUp)
        assertFalse(VelumTunnel.state == com.wireguard.android.backend.Tunnel.State.UP)
    }

    private fun tungguCatatanBoot(prefs: Prefs, batasMs: Long = 5_000): String? {
        val akhir = System.currentTimeMillis() + batasMs
        while (System.currentTimeMillis() < akhir) {
            prefs.bootRecord?.let { return it }
            Thread.sleep(25)
        }
        return prefs.bootRecord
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
