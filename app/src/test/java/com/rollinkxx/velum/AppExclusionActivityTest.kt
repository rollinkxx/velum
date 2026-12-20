package com.rollinkxx.velum

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import com.wireguard.android.backend.Tunnel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppExclusionActivityTest {

    private val storage = FakeSharedPreferences()
    private var controller: ActivityController<AppExclusionActivity>? = null

    @After
    fun tearDown() {
        controller?.destroy()
        controller = null
        SettingsActivity.prefsOverride = null
        SplitTunnelRestart.resetForTest()
    }

    /** Menunggu tugas restart di worker proses selesai, lalu menjalankan post ke main thread. */
    private fun awaitRestartWorker() {
        val latch = CountDownLatch(1)
        VelumAsync.worker.execute { latch.countDown() }
        assertTrue("worker restart tidak selesai", latch.await(5, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun oldListIsShownAndListLoads() {
        val prefs = Prefs.forTest(storage)
        prefs.excludedApps = setOf("com.example.one")
        SettingsActivity.prefsOverride = prefs

        controller = Robolectric.buildActivity(AppExclusionActivity::class.java).setup()
        val activity = requireNotNull(controller).get()

        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.quarantineNote).visibility)
        val save = activity.findViewById<Button>(R.id.save)
        val deadline = System.currentTimeMillis() + 5_000
        while (!save.isEnabled && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertTrue("daftar selesai dimuat", save.isEnabled)
        assertTrue(activity.findViewById<ViewGroup>(R.id.appList).childCount > 0)
    }

    @Test
    fun saveFailureShowsMessageAndReconcilesState() {
        val prefs = Prefs.forTest(storage)
        prefs.splitTunnelEnabled = true
        prefs.excludedApps = emptySet()
        SettingsActivity.prefsOverride = prefs

        var refreshed = false
        SplitTunnelRestart.installedOverride = { true }
        SplitTunnelRestart.tunnelUpOverride = true
        SplitTunnelRestart.restartOverride = { _, _ -> throw IllegalStateException("boom") }
        SplitTunnelRestart.refreshOverride = {
            refreshed = true
            Tunnel.State.DOWN
        }

        controller = Robolectric.buildActivity(AppExclusionActivity::class.java).setup()
        val activity = requireNotNull(controller).get()

        activity.persistAndApply(
            visible = setOf("com.example.one"),
            checked = setOf("com.example.one")
        )
        awaitRestartWorker()

        val error = activity.findViewById<TextView>(R.id.restartError)
        assertEquals(View.VISIBLE, error.visibility)
        assertEquals(activity.getString(R.string.split_tunnel_restart_failed), error.text.toString())
        assertTrue("state harus diselaraskan setelah kegagalan", refreshed)
        assertEquals(setOf("com.example.one"), prefs.excludedApps)
    }
}
