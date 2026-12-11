package com.rollinkxx.velum

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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
 * secure setting when the service is created. This class runs in its own
 * instrumentation invocation, before the route tests create a VpnService.
 */
@RunWith(AndroidJUnit4::class)
class AlwaysOnLockdownTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() {
        TestSupport.resetAppState(context)
        assumeTrue("Always-on/lockdown test requires Android API 29+", Build.VERSION.SDK_INT >= 29)
        assumeTrue("izin VPN tidak dapat diberikan di emulator", TestSupport.grantVpnConsent(context))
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
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // These are the same secure settings the system Settings UI writes;
            // shell has WRITE_SECURE_SETTINGS, so this does not need a Device Owner.
            TestSupport.shell("settings put secure always_on_vpn_app " + context.packageName)
            TestSupport.shell("settings put secure always_on_vpn_lockdown 1")
            assertEquals(
                "always_on_vpn_app tidak tersimpan",
                context.packageName,
                TestSupport.shell("settings get secure always_on_vpn_app").trim()
            )
            assertEquals(
                "always_on_vpn_lockdown tidak tersimpan",
                "1",
                TestSupport.shell("settings get secure always_on_vpn_lockdown").trim()
            )

            TestSupport.connectWithUi(scenario)
            val state = VelumTunnel.alwaysOnState()
            Log.i("VelumLeakTest", "ALWAYS_ON_STATE=$state")
            // Some emulator images expose the secure setting but do not propagate
            // it to an already-created VpnService. The behavioral lockdown probe
            // below is the authoritative assertion; log the readback for diagnosis.
            if (state?.alwaysOn != true || !state.lockdown) {
                Log.w("VelumLeakTest", "ALWAYS_ON_STATE_NOT_OBSERVED=$state")
            }

            assertEquals(
                "separate androidTest UID should reach network through active VPN",
                "CONNECTED",
                TestSupport.networkProbe()
            )
            val vpnServiceComponent =
                context.packageName + "/com.wireguard.android.backend.GoBackend\$VpnService"
            val disableOutput = TestSupport.shell("pm disable-user --user 0 '$vpnServiceComponent'")
            assertFalse(
                "could not disable VPN service component: " + disableOutput,
                disableOutput.contains("Error", true)
            )
            assertTrue(
                "lockdown did not block separate androidTest UID after VpnService stopped",
                TestSupport.waitFor(20_000) {
                    TestSupport.networkProbe().startsWith("BLOCKED:")
                }
            )
        }
    }
}
