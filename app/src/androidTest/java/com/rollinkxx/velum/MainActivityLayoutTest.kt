package com.rollinkxx.velum

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.SystemClock
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/** Mengunci dashboard agar tetap memiliki satu-satunya kontrol aksi koneksi. */
@RunWith(AndroidJUnit4::class)
class MainActivityLayoutTest {

    private fun tombol(akar: View): List<Button> {
        val hasil = mutableListOf<Button>()
        if (akar is Button) hasil.add(akar)
        if (akar is ViewGroup) {
            for (i in 0 until akar.childCount) hasil.addAll(tombol(akar.getChildAt(i)))
        }
        return hasil
    }

    @Test
    fun hanyaAdaSatuTombolDanStatusTerbaca() {
        ActivityScenario.launch(MainActivity::class.java).use { skenario ->
            skenario.onActivity { aktivitas ->
                val semuaTombol = tombol(aktivitas.window.decorView)
                assertEquals(1, semuaTombol.size)
                assertEquals("⏻", semuaTombol[0].text.toString())
                assertEquals(
                    aktivitas.getString(R.string.ui_power_connect),
                    semuaTombol[0].contentDescription.toString()
                )

                val status = aktivitas.findViewById<TextView>(R.id.status)
                assertEquals(
                    aktivitas.getString(R.string.ui_status_off),
                    status.text.toString()
                )
                assertTrue(status.textSize >= 16f)

                val endpoint = aktivitas.findViewById<TextView>(R.id.endpoint)
                assertTrue(endpoint.text.toString().isNotBlank())
                assertNotNull(aktivitas.findViewById<TextView>(R.id.totalTransfer))
                assertNotNull(aktivitas.findViewById<TextView>(R.id.rxTotal))
                assertNotNull(aktivitas.findViewById<TextView>(R.id.txTotal))
            }
        }
    }

    @Test
    fun kartuLiveDanTotalTampilTanpaGrafik() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<View>(R.id.liveCard))
                assertNotNull(activity.findViewById<View>(R.id.totalCard))
                assertNotNull(activity.findViewById<TextView>(R.id.liveBadge))
                assertNotNull(activity.findViewById<TextView>(R.id.rxSpeed))
                assertNotNull(activity.findViewById<TextView>(R.id.txSpeed))
                assertNotNull(activity.findViewById<TextView>(R.id.totalTransfer))
                assertNotNull(activity.findViewById<View>(R.id.liveBarDown))
                assertNotNull(activity.findViewById<View>(R.id.liveBarUp))
            }
        }
    }

    @Test
    fun landscapeDashboardKeepsPrimaryComponentsInsideViewport() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            // Orientation changes/recreation are asynchronous and can take longer on
            // slower emulator runners. Do not accidentally inspect the portrait layout
            // while running landscape-only clipping assertions.
            val deadline = SystemClock.uptimeMillis() + 5_000L
            var landscapeReady = false
            while (!landscapeReady && SystemClock.uptimeMillis() < deadline) {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    val root = activity.findViewById<LinearLayout>(R.id.root)
                    landscapeReady =
                        activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
                        root.orientation == LinearLayout.HORIZONTAL
                }
                if (!landscapeReady) SystemClock.sleep(50L)
            }
            assertTrue("landscape resource layout must be applied before bounds checks", landscapeReady)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val root = activity.findViewById<View>(R.id.root)
                assertTrue(root is LinearLayout)
                assertFalse(root is ScrollView)
                val rootPosition = IntArray(2)
                root.getLocationOnScreen(rootPosition)
                val rootRight = rootPosition[0] + root.width
                val rootBottom = rootPosition[1] + root.height
                for (id in listOf(R.id.action, R.id.message, R.id.rxSpeed, R.id.txSpeed,
                    R.id.rxTotal, R.id.txTotal, R.id.totalTransfer, R.id.version)) {
                    val view = activity.findViewById<View>(id)
                    val position = IntArray(2)
                    view.getLocationOnScreen(position)
                    val viewName = activity.resources.getResourceEntryName(id)
                    assertTrue("$viewName clipped left: view=${position[0]}, root=${rootPosition[0]}", position[0] >= rootPosition[0])
                    assertTrue("$viewName clipped right: viewRight=${position[0] + view.width}, rootRight=$rootRight", position[0] + view.width <= rootRight)
                    assertTrue("$viewName clipped top: view=${position[1]}, root=${rootPosition[1]}", position[1] >= rootPosition[1])
                    assertTrue("$viewName clipped bottom: viewBottom=${position[1] + view.height}, rootBottom=$rootBottom", position[1] + view.height <= rootBottom)
                }
                val totalHeightPx = activity.findViewById<View>(R.id.totalTransfer).height
                val minimumTotalHeightPx =
                    (10f * activity.resources.displayMetrics.density).toInt()
                assertTrue(
                    "landscape total transfer should remain readable",
                    totalHeightPx >= minimumTotalHeightPx
                )
            }
        }
    }

    @Test
    fun longConnectionDiagnosticWrapsWithoutEllipsizing() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val message = activity.findViewById<TextView>(R.id.message)
                assertTrue("diagnostic must allow more than one line", message.maxLines > 1)
                message.text = "Sambungan ditutup sistem. Periksa Always-on VPN dan blokir koneksi tanpa VPN pada pengaturan VPN, lalu coba lagi."
                val width = message.width
                assertTrue("message view must have a measured width", width > 0)
                message.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                )
                message.layout(0, 0, width, message.measuredHeight)
                assertTrue("diagnostic should wrap to multiple lines", message.lineCount >= 2)
                val layout = message.layout
                assertNotNull(layout)
                for (line in 0 until layout.lineCount) {
                    assertEquals("diagnostic line $line must not be ellipsized", 0, layout.getEllipsisCount(line))
                }
            }
        }
    }

    @Test
    fun dashboardScrollKeepsFooterReachableOnShortViewport() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val root = activity.findViewById<View>(R.id.root)
                assertTrue("root must remain a LinearLayout for system insets", root is LinearLayout)
                assertFalse("root itself must not be a ScrollView", root is ScrollView)
                assertTrue("root should be measured", root.height > 0)

                val scroll = activity.findViewById<ScrollView>(R.id.dashboardScroll)
                assertNotNull("dashboard must expose a scroll container", scroll)
                assertTrue("scroll container must fill the available viewport", scroll.isFillViewport)

                val total = activity.findViewById<TextView>(R.id.totalTransfer)
                val action = activity.findViewById<Button>(R.id.action)
                val version = activity.findViewById<TextView>(R.id.version)
                assertTrue("total transfer card should have a useful height", total.height > 0)
                assertTrue("power action should be visible before scrolling", action.height > 0)

                // On a short viewport the footer may be below the fold. It must either
                // already be visible or belong to content that the ScrollView can reach.
                val footerBounds = Rect()
                scroll.offsetDescendantRectToMyCoords(version, footerBounds)
                val footerVisible = footerBounds.top >= 0 && footerBounds.bottom <= scroll.height
                val footerReachable = scroll.canScrollVertically(1) && version.isShown
                assertTrue(
                    "version footer must be visible or reachable by scrolling " +
                        "(content=${scroll.getChildAt(0).height}px, viewport=${scroll.height}px)",
                    footerVisible || footerReachable
                )
            }
        }
    }
}
