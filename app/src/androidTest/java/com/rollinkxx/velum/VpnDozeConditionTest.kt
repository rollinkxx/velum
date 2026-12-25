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
import org.junit.Assert.assertEquals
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
        // Handshake WireGuard dapat berubah karena rekey/keepalive normal; itu BUKAN bukti
        // watchdog bekerja. Bukti "tidak melawan sistem" = state UP sepanjang jendela +
        // tidak ada log watchdog + sesi tidak di-reset (upSince tetap).
        val beforeUpSince = VelumTunnel.upSinceElapsedMs
        assertTrue("tunnel harus UP sebelum Doze", beforeUpSince > 0L)
        val outputs = StringBuilder()
        try {
            // Emulator dianggap charging dan DeviceIdleController belum aktif; siapkan dulu.
            outputs.append(run("dumpsys battery unplug"))
            outputs.append(run("dumpsys deviceidle enable all"))
            outputs.append(run("input keyevent 26"))
            outputs.append(run("dumpsys deviceidle force-idle"))
            if (!isIdle()) {
                fail("tidak dapat memaksa Doze; output perintah:\n$outputs")
            }
            assertTrue("Doze tidak aktif di awal jendela", deepIdle())
            assertTrue("Tunnel tidak UP di awal jendela Doze", VelumTunnel.state == Tunnel.State.UP)

            shell("logcat -c")

            Thread.sleep(45_000)
            assertTrue("Tunnel tidak UP di tengah jendela Doze", VelumTunnel.state == Tunnel.State.UP)

            Thread.sleep(45_000)
            assertTrue("Tunnel tidak UP di akhir jendela Doze", VelumTunnel.state == Tunnel.State.UP)
            assertTrue("Doze tidak aktif di akhir jendela", deepIdle())

            val watchdogLine = shell("logcat -d -s Velum:W")
                .lineSequence()
                .firstOrNull { it.contains("watchdog: handshake basi") }
            if (watchdogLine != null) {
                fail("watchdog memicu recovery saat Doze: $watchdogLine")
            }

            assertEquals(
                "sesi di-reset saat Doze (upSince berubah)",
                beforeUpSince,
                VelumTunnel.upSinceElapsedMs
            )
        } finally {
            run("dumpsys deviceidle unforce")
            run("dumpsys deviceidle disable all")
            run("dumpsys battery reset")
            run("input keyevent 26")
        }
        assertTrue("Tunnel turun setelah keluar Doze", VelumTunnel.state == Tunnel.State.UP)
    }

    private fun run(command: String): String {
        val out = shell(command)
        return "$ $command\n$out\n"
    }

    private fun isIdle(): Boolean {
        if (deepIdle()) return true
        return shell("dumpsys deviceidle").contains("mState=IDLE")
    }

    private fun deepIdle(): Boolean =
        shell("dumpsys deviceidle get deep").trim().equals("IDLE", ignoreCase = true)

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
