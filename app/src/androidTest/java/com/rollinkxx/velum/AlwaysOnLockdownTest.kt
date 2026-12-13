package com.rollinkxx.velum

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wireguard.android.backend.Tunnel
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

/**
 * Always-on/lockdown is sensitive to the VpnService lifetime: Android reads the
 * setting when the service is created. This class runs in its own instrumentation
 * invocation, before the route tests create a VpnService, and only when the leak
 * runner sets `velumLeak=true`.
 */
@RunWith(AndroidJUnit4::class)
class AlwaysOnLockdownTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() {
        // Uji khusus leak-emulator. Di jalur instrumentasi biasa, kelas ini berhenti
        // sebagai no-op (hijau) — bukan assumption, karena AGP mencatatnya sebagai gagal.
        if (!TestSupport.isLeakRun()) return
        assertTrue(
            "VPN/policy state sebelumnya tidak bersih",
            TestSupport.resetVpnState(context)
        )
        assumeTrue("Always-on/lockdown test requires Android API 29+", Build.VERSION.SDK_INT >= 29)
        assumeTrue("izin VPN tidak dapat diberikan di emulator", TestSupport.grantVpnConsent(context))
        assertTrue(
            "Device Owner/Always-on tidak dapat dikonfigurasi di emulator ini",
            TestSupport.configureAlwaysOnLockdown(context)
        )
    }

    @After
    fun tearDown() {
        TestSupport.clearAlwaysOnLockdown(context)
        val prefs = runCatching { Prefs.of(context) }.getOrNull()
        if (prefs != null) runCatching { VelumTunnel.cancelIntent(prefs) }
        runCatching { ReconnectMonitor.stop(context) }
        runCatching { VelumTunnel.down(context) }
        TestSupport.resetAppState(context)
    }

    @Test
    fun alwaysOnLockdownBlocksSeparateTestAppUidWhenVpnServiceIsUnavailable() {
        if (!TestSupport.isLeakRun()) return
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            TestSupport.connectWithUi(scenario)
            val state = VelumTunnel.alwaysOnState()
            Log.i("VelumLeakTest", "ALWAYS_ON_STATE=$state")
            assertTrue(
                "Velum VpnService did not observe Always-on and lockdown enabled: $state",
                state?.alwaysOn == true && state.lockdown
            )

            assertEquals(
                "separate androidTest UID should reach network through active VPN",
                "CONNECTED",
                TestSupport.probeFromTestUid("before-" + System.nanoTime())
            )
            val vpnServiceComponent =
                context.packageName + "/com.wireguard.android.backend.GoBackend\$VpnService"
            val disableOutput = TestSupport.shell("pm disable-user --user 0 '$vpnServiceComponent'")
            assertFalse(
                "could not disable VPN service component: " + disableOutput,
                disableOutput.contains("Error", true)
            )
            // pm disable-user only blocks future starts; it does not stop the
            // running VpnService. Stop it explicitly, otherwise traffic keeps
            // flowing through the still-up tunnel.
            runCatching { VelumTunnel.down(context) }
            TestSupport.shell("am stopservice -n '$vpnServiceComponent'")
            assertTrue(
                "VpnService still UP after it was disabled",
                TestSupport.waitFor(20_000) { VelumTunnel.state != Tunnel.State.UP }
            )
            val afterDisable = TestSupport.probeFromTestUid("after-" + System.nanoTime())
            assertTrue(
                "lockdown did not block separate androidTest UID after VpnService stopped: $afterDisable",
                afterDisable.startsWith("BLOCKED:")
            )
        }
    }
}
