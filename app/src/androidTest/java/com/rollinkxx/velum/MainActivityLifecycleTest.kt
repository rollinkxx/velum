package com.rollinkxx.velum

import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class MainActivityLifecycleTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before
    fun setUp() {
        TestSupport.resetAppState(context)
        // API 33+: dialog POST_NOTIFICATIONS dari onCreate mem-pause Activity dan
        // membuat recreate() menunggu RESUMED tanpa batas. Ini prasyarat lingkungan,
        // bukan perubahan perilaku aplikasi.
        assumeTrue(
            "Izin notifikasi tidak dapat diberikan di emulator",
            TestSupport.grantNotificationPermission(context)
        )
    }

    @After
    fun tearDown() {
        TestSupport.resetAppState(context)
    }

    @Test
    fun launchesWithoutCrashOnColdStart() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<Button>(R.id.toggle))
            }
        }
    }

    @Test
    fun recreateDuringInFlightConnectDoesNotCrash() {
        assumeTrue("Izin VPN tidak dapat diberikan di emulator", TestSupport.grantVpnConsent(context))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.findViewById<Button>(R.id.toggle).performClick() }
            scenario.recreate()
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<Button>(R.id.toggle))
            }
        }
    }

    @Test
    fun executorIsShutDownOnDestroy() {
        val activityRef = AtomicReference<MainActivity>()
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { activityRef.set(it) }
        scenario.close()

        val activity = activityRef.get()
        val field = MainActivity::class.java.getDeclaredField("endpointWorker")
        field.isAccessible = true
        val executor = field.get(activity) as ExecutorService
        assertTrue("endpointWorker harus shutdown setelah Activity dihancurkan", executor.isShutdown)
    }
}
