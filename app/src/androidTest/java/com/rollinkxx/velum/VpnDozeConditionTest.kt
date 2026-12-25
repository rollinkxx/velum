package com.rollinkxx.velum

import android.content.Context
import android.os.ParcelFileDescriptor
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wireguard.android.backend.Tunnel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Skenario Doze (D-07, eksperimental). Bukan gate rilis.
 *
 * Menghubungkan WARP nyata lalu memaksa perangkat masuk Doze (deviceidle force-idle)
 * dan memastikan tunnel tetap UP serta watchdog tidak melawan sistem. Tidak ada skip:
 * bila semua perintah Doze gagal, tes gagal dengan output perintah.
 */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VpnDozeConditionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() {
        val prefs = Prefs.of(context)
        runCatching { VelumTunnel.cancelIntent(prefs) }
        runCatching { ReconnectMonitor.stop(context) }
        runCatching { VelumTunnel.down(context) }
        waitFor(20_000) { VelumTunnel.state != Tunnel.State.UP }
        runCatching { VelumApi.unregister(prefs) }
        prefs.clear()
        prefs.wasUp = false

        val pkg = context.packageName
        shell("appops set $pkg ACTIVATE_VPN allow")
        connect()
    }

    @After
    fun tearDown() {
        runCatching { shell("dumpsys deviceidle unforce") }
        runCatching { shell("cmd deviceidle unforce") }
        runCatching { shell("am set-inactive ${context.packageName} false") }
        val prefs = runCatching { Prefs.of(context) }.getOrNull() ?: return
        runCatching { VelumTunnel.cancelIntent(prefs) }
        runCatching { ReconnectMonitor.stop(context) }
        runCatching { VelumTunnel.down(context) }
        waitFor(20_000) { VelumTunnel.state != Tunnel.State.UP }
        runCatching { VelumApi.unregister(prefs) }
    }

    @Test
    fun dozeDoesNotBreakTunnelOrFightSystem() {
        val pkg = context.packageName
        val attempts = listOf(
            "dumpsys deviceidle force-idle",
            "cmd deviceidle force-idle",
            "am set-inactive $pkg true"
        )
        val outputs = StringBuilder()
        var forced = false
        for (command in attempts) {
            val out = shell(command)
            outputs.append("$ ").append(command).append('\n').append(out).append('\n')
            if (isIdle()) {
                forced = true
                break
            }
        }
        if (!forced) {
            fail("tidak dapat memaksa Doze; output perintah:\n$outputs")
        }

        Thread.sleep(90_000)
        assertTrue("Tunnel turun saat Doze", VelumTunnel.state == Tunnel.State.UP)

        shell("dumpsys deviceidle unforce")
        shell("cmd deviceidle unforce")
        shell("am set-inactive $pkg false")
        assertTrue("Tunnel turun setelah keluar Doze", VelumTunnel.state == Tunnel.State.UP)
    }

    private fun isIdle(): Boolean {
        val dump = shell("dumpsys deviceidle")
        return dump.contains("mState=IDLE") || dump.contains("forced in to idle", ignoreCase = true)
    }

    private fun connect() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val sessionStartedAtMs = System.currentTimeMillis()
            scenario.onActivity { it.findViewById<Button>(R.id.action).performClick() }
            val connected = waitFor(240_000) {
                VelumTunnel.state == Tunnel.State.UP &&
                    (VelumTunnel.traffic(context)?.latestHandshakeMs ?: 0L) > sessionStartedAtMs
            }
            assertTrue("Registrasi/handshake gagal sebelum skenario Doze", connected)
        }
    }

    private fun shell(command: String): String {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use { it.readText() }
    }

    private fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(250)
        }
        return condition()
    }
}
