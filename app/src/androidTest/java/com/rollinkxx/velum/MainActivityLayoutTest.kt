package com.rollinkxx.velum

import android.content.pm.ActivityInfo
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.test.core.app.ActivityScenario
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
                assertNotNull(aktivitas.findViewById<TrafficGraphView>(R.id.trafficGraph))
            }
        }
    }

    @Test
    fun landscapeDashboardKeepsPrimaryComponentsInsideViewport() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            scenario.onActivity { activity ->
                val root = activity.findViewById<View>(R.id.root)
                assertTrue(root is LinearLayout)
                assertFalse(root is ScrollView)
                val rootPosition = IntArray(2)
                root.getLocationOnScreen(rootPosition)
                val rootRight = rootPosition[0] + root.width
                val rootBottom = rootPosition[1] + root.height
                for (id in listOf(R.id.action, R.id.message, R.id.rxSpeed, R.id.txSpeed,
                    R.id.rxTotal, R.id.txTotal, R.id.trafficGraph, R.id.version)) {
                    val view = activity.findViewById<View>(id)
                    val position = IntArray(2)
                    view.getLocationOnScreen(position)
                    assertTrue("view $id clipped left", position[0] >= rootPosition[0])
                    assertTrue("view $id clipped right", position[0] + view.width <= rootRight)
                    assertTrue("view $id clipped top", position[1] >= rootPosition[1])
                    assertTrue("view $id clipped bottom", position[1] + view.height <= rootBottom)
                }
                val graphHeightPx = activity.findViewById<TrafficGraphView>(R.id.trafficGraph).height
                val minimumGraphHeightPx =
                    (30f * activity.resources.displayMetrics.density).toInt()
                assertTrue(
                    "landscape graph should be at least 30dp (actual ${graphHeightPx}px)",
                    graphHeightPx >= minimumGraphHeightPx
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
    fun dashboardFixedAndKeyComponentsStayInsideViewport() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val root = activity.findViewById<View>(R.id.root)
                assertTrue("root must be a fixed LinearLayout", root is LinearLayout)
                assertFalse("root must not be scrollable", root is ScrollView)
                assertTrue("root should be measured", root.height > 0)

                val graph = activity.findViewById<TrafficGraphView>(R.id.trafficGraph)
                val action = activity.findViewById<Button>(R.id.action)
                val version = activity.findViewById<TextView>(R.id.version)
                assertTrue("graph should remain visible", graph.height >= 42)

                val rootPosition = IntArray(2)
                root.getLocationOnScreen(rootPosition)
                val bottom = rootPosition[1] + root.height
                for (view in listOf(action, graph, version)) {
                    val position = IntArray(2)
                    view.getLocationOnScreen(position)
                    assertTrue("view ${view.id} is clipped below the dashboard",
                        position[1] + view.height <= bottom)
                }
            }
        }
    }
}
