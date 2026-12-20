package com.rollinkxx.velum

import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wireguard.android.backend.Tunnel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Membuktikan sakelar split tunnel tidak membuat aplikasi crash saat perubahan
 * diterapkan ke tunnel yang sedang UP (disimulasikan lewat seam `SplitTunnelRestart`)
 * dan kegagalan restart terlihat oleh pengguna.
 */
@RunWith(AndroidJUnit4::class)
class SplitTunnelRestartInstrumentedTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        SettingsActivity.prefsOverride = null
        SplitTunnelRestart.resetForTest()
    }

    @Test
    fun toggleWhileTunnelUpFailureDoesNotCrashAndShowsMessage() {
        val name = "split-restart-test-${System.nanoTime()}"
        val prefs = Prefs.forTest(context.getSharedPreferences(name, Context.MODE_PRIVATE))
        prefs.excludedApps = setOf("com.example.one")
        SettingsActivity.prefsOverride = prefs

        var refreshed = false
        SplitTunnelRestart.installedOverride = { true }
        SplitTunnelRestart.tunnelUpOverride = true
        SplitTunnelRestart.restartOverride = { _, _ -> throw IllegalStateException("boom") }
        SplitTunnelRestart.refreshOverride = {
            refreshed = true
            Tunnel.State.DOWN
        }

        val scenario = ActivityScenario.launch(SettingsActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.findViewById<SwitchCompat>(R.id.splitTunnelToggle).isChecked = true
            }
            val latch = CountDownLatch(1)
            VelumAsync.worker.execute { latch.countDown() }
            assertTrue("worker restart tidak selesai", latch.await(5, TimeUnit.SECONDS))
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            scenario.onActivity { activity ->
                val error = activity.findViewById<TextView>(R.id.splitTunnelError)
                assertEquals(View.VISIBLE, error.visibility)
                assertEquals(
                    activity.getString(R.string.split_tunnel_restart_failed),
                    error.text.toString()
                )
            }
        } finally {
            scenario.close()
        }
        assertTrue("state harus diselaraskan setelah kegagalan", refreshed)
    }
}
