package com.rollinkxx.velum

import android.content.res.Configuration
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Mengunci dashboard referensi: portrait dengan scroll adaptif, satu aksi di bawah. */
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
    fun dashboardFixedPortraitDenganSatuAksiBawah() {
        ActivityScenario.launch(MainActivity::class.java).use { skenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            skenario.onActivity { aktivitas ->
                assertEquals(
                    Configuration.ORIENTATION_PORTRAIT,
                    aktivitas.resources.configuration.orientation
                )
                val root = aktivitas.findViewById<View>(R.id.root)
                assertTrue(root is ScrollView)
                assertTrue((root as ScrollView).isFillViewport)

                val semuaTombol = tombol(aktivitas.window.decorView)
                assertEquals(1, semuaTombol.size)
                assertEquals(
                    aktivitas.getString(R.string.btn_connect),
                    semuaTombol[0].text.toString()
                )
                assertEquals(
                    aktivitas.getString(R.string.ui_power_connect),
                    semuaTombol[0].contentDescription.toString()
                )

                val status = aktivitas.findViewById<TextView>(R.id.status)
                assertEquals(aktivitas.getString(R.string.ui_status_off), status.text.toString())
                assertTrue(status.textSize >= 16f)

                val pill = aktivitas.findViewById<TextView>(R.id.statePill)
                assertEquals(aktivitas.getString(R.string.ui_pill_connect), pill.text.toString())
                assertFalse("pill hanya label, tidak boleh diklik", pill.isClickable)

                assertNotNull(aktivitas.findViewById<View>(R.id.statusIcon))
                assertNotNull(aktivitas.findViewById<View>(R.id.liveCard))
                assertNotNull(aktivitas.findViewById<View>(R.id.totalCard))
                assertNotNull(aktivitas.findViewById<TextView>(R.id.liveCardTitle))
                assertNotNull(aktivitas.findViewById<TextView>(R.id.totalTransfer))
                assertNotNull(aktivitas.findViewById<View>(R.id.liveBarDown))
                assertNotNull(aktivitas.findViewById<View>(R.id.liveBarUp))
                assertNotNull(aktivitas.findViewById<View>(R.id.trafficGraph))
                assertNotNull(aktivitas.findViewById<View>(R.id.testAction))
                assertNotNull(aktivitas.findViewById<View>(R.id.settingsAction))

            }
        }
    }

    /** Bar laju hanya ada pada tema Obsidian; tema Hardware memakai VU ladder. */
    @Test
    fun rateBarTetapDiDalamKartuLive() {
        val prefs = Prefs.of(InstrumentationRegistry.getInstrumentation().targetContext)
        val original = prefs.theme
        prefs.theme = AppTheme.OBSIDIAN
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    val live = activity.findViewById<View>(R.id.liveCard) as ViewGroup
                    val bar = activity.findViewById<View>(R.id.liveBar)
                    assertTrue(bar.width > 0)
                    assertTrue("bar bottom=${bar.bottom}, live height=${live.height}", bar.bottom <= live.height)
                }
            }
        } finally {
            prefs.theme = original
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
    fun frontDepthBaselineTidakMenggulirDi360x800() {
        val prefs = Prefs.of(InstrumentationRegistry.getInstrumentation().targetContext)
        val original = prefs.theme
        try {
            prefs.theme = AppTheme.FRONT_DEPTH
            ActivityScenario.launch(MainActivity::class.java).use { skenario ->
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                skenario.onActivity { aktivitas ->
                    val akar = aktivitas.findViewById<ScrollView>(R.id.root)
                    val density = aktivitas.resources.displayMetrics.density
                    val lebar = (360 * density).toInt()
                    val tinggi = (800 * density).toInt()
                    akar.measure(
                        View.MeasureSpec.makeMeasureSpec(lebar, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(tinggi, View.MeasureSpec.EXACTLY)
                    )
                    akar.layout(0, 0, lebar, tinggi)
                    val konten = akar.getChildAt(0)
                    assertTrue(
                        "C 360x800 font 1.0 tidak boleh menggulir: konten=${konten.height} root=${akar.height}",
                        konten.height <= akar.height + 1
                    )
                    assertEquals(View.GONE, aktivitas.findViewById<View>(R.id.ledgerMeta).visibility)
                    assertEquals(View.VISIBLE, aktivitas.findViewById<View>(R.id.arusRow).visibility)
                    assertEquals(View.GONE, aktivitas.findViewById<View>(R.id.statusIcon).visibility)
                    val grafik = aktivitas.findViewById<View>(R.id.trafficGraph)
                    assertEquals(View.VISIBLE, grafik.visibility)
                    assertTrue("grafik C harus terlihat", grafik.height > 0)
                }
            }
        } finally {
            prefs.theme = original
        }
    }
}
