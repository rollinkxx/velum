package com.rollinkxx.velum

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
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
}
