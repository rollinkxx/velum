package com.rollinkxx.velum

import android.os.Looper
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import com.wireguard.android.backend.Tunnel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class SettingsActivityTest {

    private val storage = FakeSharedPreferences()
    private var controller: ActivityController<SettingsActivity>? = null

    @After
    fun tearDown() {
        controller?.get()?.finish()
        controller = null
        SettingsActivity.prefsOverride = null
        SplitTunnelRestart.resetForTest()
    }

    private fun setPrefs(): Prefs = Prefs.forTest(storage).also { SettingsActivity.prefsOverride = it }

    private fun launch(): SettingsActivity {
        controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        return requireNotNull(controller).get()
    }

    /** Menunggu tugas restart di worker proses selesai, lalu menjalankan post ke main thread. */
    private fun awaitRestartWorker() {
        val latch = CountDownLatch(1)
        VelumAsync.worker.execute { latch.countDown() }
        assertTrue("worker restart tidak selesai", latch.await(5, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun defaultOffShowsWarningAndNoExclusions() {
        setPrefs()
        val activity = launch()

        assertFalse(activity.findViewById<SwitchCompat>(R.id.splitTunnelToggle).isChecked)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.splitTunnelWarning).visibility)
        assertEquals(
            activity.getString(R.string.split_tunnel_status_none),
            activity.findViewById<TextView>(R.id.splitTunnelStatus).text.toString()
        )
        assertEquals(View.GONE, activity.findViewById<View>(R.id.splitTunnelQuarantine).visibility)
    }

    @Test
    fun oldListWithoutExplicitChoiceIsShownAsQuarantine() {
        setPrefs().excludedApps = setOf("com.example.one", "com.example.two")
        val activity = launch()

        assertFalse(activity.findViewById<SwitchCompat>(R.id.splitTunnelToggle).isChecked)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.splitTunnelQuarantine).visibility)
        assertEquals(
            activity.getString(R.string.split_tunnel_status_off_count, 2),
            activity.findViewById<TextView>(R.id.splitTunnelStatus).text.toString()
        )
    }

    @Test
    fun enabledWithExclusionsShowsCountAndClearsQuarantine() {
        setPrefs().apply {
            excludedApps = setOf("com.example.one", "com.example.two")
            splitTunnelEnabled = true
        }
        val activity = launch()

        assertTrue(activity.findViewById<SwitchCompat>(R.id.splitTunnelToggle).isChecked)
        assertEquals(
            activity.getString(R.string.split_tunnel_status_count_idle, 2),
            activity.findViewById<TextView>(R.id.splitTunnelStatus).text.toString()
        )
        assertEquals(View.GONE, activity.findViewById<View>(R.id.splitTunnelQuarantine).visibility)
    }

    @Test
    fun togglingOnRecordsExplicitChoice() {
        val prefs = setPrefs()
        val activity = launch()

        activity.findViewById<SwitchCompat>(R.id.splitTunnelToggle).isChecked = true

        assertTrue(prefs.splitTunnelEnabled)
        assertTrue(prefs.hasSplitTunnelChoice)
        assertEquals(
            activity.getString(R.string.split_tunnel_status_on_empty_idle),
            activity.findViewById<TextView>(R.id.splitTunnelStatus).text.toString()
        )
    }

    @Test
    fun layoutDoesNotClipHorizontallyAtReferenceViewport() {
        setPrefs()
        val activity = launch()
        val root = activity.findViewById<ScrollView>(R.id.root)
        val density = activity.resources.displayMetrics.density
        root.measure(
            View.MeasureSpec.makeMeasureSpec((360 * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((640 * density).toInt(), View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)

        val content = root.getChildAt(0)
        assertTrue("konten tidak boleh melebar keluar viewport", content.measuredWidth <= root.measuredWidth)
        assertTrue(
            "baris Kelola aplikasi harus target sentuh memadai",
            activity.findViewById<View>(R.id.manageAppsRow).height >= 48 * density
        )
    }

    @Test
    fun restartFailureShowsMessageAndReconcilesState() {
        val prefs = setPrefs()
        prefs.excludedApps = setOf("com.example.one")
        var refreshed = false
        SplitTunnelRestart.installedOverride = { true }
        SplitTunnelRestart.tunnelUpOverride = true
        SplitTunnelRestart.restartOverride = { _, _ -> throw IllegalStateException("boom") }
        SplitTunnelRestart.refreshOverride = {
            refreshed = true
            Tunnel.State.DOWN
        }
        val activity = launch()

        activity.findViewById<SwitchCompat>(R.id.splitTunnelToggle).isChecked = true
        awaitRestartWorker()

        val error = activity.findViewById<TextView>(R.id.splitTunnelError)
        assertEquals(View.VISIBLE, error.visibility)
        assertEquals(activity.getString(R.string.split_tunnel_restart_failed), error.text.toString())
        assertTrue("state harus diselaraskan setelah kegagalan", refreshed)
    }

    @Test
    fun togglingOnWithEmptyListDoesNotRestart() {
        val prefs = setPrefs()
        var restarted = false
        SplitTunnelRestart.installedOverride = { true }
        SplitTunnelRestart.tunnelUpOverride = true
        SplitTunnelRestart.restartOverride = { _, _ -> restarted = true }
        SplitTunnelRestart.refreshOverride = { Tunnel.State.DOWN }
        val activity = launch()

        activity.findViewById<SwitchCompat>(R.id.splitTunnelToggle).isChecked = true
        awaitRestartWorker()

        assertTrue(prefs.splitTunnelEnabled)
        assertFalse("daftar kosong tidak boleh memicu restart", restarted)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.splitTunnelError).visibility)
    }

    @Test
    fun enabledStatusDoesNotClaimActiveWhileTunnelDown() {
        setPrefs().apply {
            excludedApps = setOf("com.example.one", "com.example.two")
            splitTunnelEnabled = true
        }
        val activity = launch()

        assertEquals(
            activity.getString(R.string.split_tunnel_status_count_idle, 2),
            activity.findViewById<TextView>(R.id.splitTunnelStatus).text.toString()
        )
    }
}
