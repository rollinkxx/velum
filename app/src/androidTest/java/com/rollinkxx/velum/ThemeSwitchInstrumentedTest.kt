package com.rollinkxx.velum

import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Ganti tema di perangkat/emulator: dialog terbuka, pilihan tersimpan, layar
 * dibuat ulang tanpa crash, dan blok khas tema langsung berganti.
 */
@RunWith(AndroidJUnit4::class)
class ThemeSwitchInstrumentedTest {

    private fun prefs(): Prefs =
        Prefs.of(InstrumentationRegistry.getInstrumentation().targetContext)

    @Test
    fun gantiTemaBerlakuTanpaCrash() {
        val prefs = prefs()
        val original = prefs.theme
        try {
            prefs.theme = AppTheme.HARDWARE
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    assertEquals("HARDWARE 3D", activity.findViewById<TextView>(R.id.themeChip).text.toString())
                    assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.arusRow).visibility)
                    assertEquals(View.GONE, activity.findViewById<View>(R.id.ledgerMeta).visibility)
                    assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.telemetryConsole).visibility)
                }

                pilihTema(scenario, R.string.theme_name_obsidian, AppTheme.OBSIDIAN)
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    assertEquals(AppTheme.OBSIDIAN, prefs.theme)
                    assertEquals("OBSIDIAN", activity.findViewById<TextView>(R.id.themeChip).text.toString())
                    assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.ledgerMeta).visibility)
                    assertEquals(View.GONE, activity.findViewById<View>(R.id.arusRow).visibility)
                    assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.trafficGraph).visibility)
                }

                pilihTema(scenario, R.string.theme_name_front_depth, AppTheme.FRONT_DEPTH)
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    assertEquals(AppTheme.FRONT_DEPTH, prefs.theme)
                    assertEquals("FRONT DEPTH", activity.findViewById<TextView>(R.id.themeChip).text.toString())
                    assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.arusRow).visibility)
                    assertEquals(View.GONE, activity.findViewById<View>(R.id.telemetryConsole).visibility)
                    assertEquals(View.GONE, activity.findViewById<View>(R.id.ledgerMeta).visibility)
                    assertEquals(View.GONE, activity.findViewById<View>(R.id.statusIcon).visibility)
                    val grafik = activity.findViewById<View>(R.id.trafficGraph)
                    assertEquals(View.VISIBLE, grafik.visibility)
                    assertTrue("grafik C harus terlihat", grafik.height > 0)
                }

                pilihTema(scenario, R.string.theme_name_hardware, AppTheme.HARDWARE)
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    assertEquals(AppTheme.HARDWARE, prefs.theme)
                    assertEquals("HARDWARE 3D", activity.findViewById<TextView>(R.id.themeChip).text.toString())
                    assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.arusRow).visibility)
                }
            }
        } finally {
            prefs.theme = original
        }
    }

    /**
     * Klik chip langsung di main thread agar tidak bergantung pada window focus
     * setelah Activity dibuat ulang; item dialog dipilih lewat listener-nya agar
     * injeksi input yang hilang pada emulator lambat tidak membuat tes flaky.
     */
    private fun pilihTema(
        scenario: ActivityScenario<MainActivity>,
        label: Int,
        expected: AppTheme
    ) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        var before: MainActivity? = null
        scenario.onActivity { before = it }
        scenario.onActivity { activity ->
            activity.findViewById<TextView>(R.id.themeChip).performClick()
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        scenario.onActivity { activity ->
            val dialog = ThemeController.lastDialog
            assertNotNull("dialog tema tidak terbuka", dialog)
            assertTrue("dialog tema tidak tampil", dialog!!.isShowing)
            val index = AppTheme.entries.indexOf(expected)
            assertEquals(activity.getString(label), dialog.listView.adapter.getItem(index).toString())
            dialog.listView.performItemClick(null, index, index.toLong())
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()

        // recreate() berjalan asinkron; tunggu instance Activity baru sebelum
        // dialog berikutnya dibuka agar dialog tidak menempel pada Activity lama.
        val deadline = SystemClock.uptimeMillis() + 5_000
        var current: MainActivity? = null
        while (SystemClock.uptimeMillis() < deadline) {
            try {
                scenario.onActivity { current = it }
            } catch (_: RuntimeException) {
                current = null
            }
            if (current != null && current !== before) break
            Thread.sleep(100)
        }
        assertNotNull("Activity tidak dibuat ulang setelah ganti tema", current)
        assertNotSame("Activity tidak dibuat ulang setelah ganti tema", before, current)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        scenario.onActivity { activity ->
            assertEquals(expected, prefs().theme)
            assertEquals(
                ThemeController.chipLabel(activity, expected),
                activity.findViewById<TextView>(R.id.themeChip).text.toString()
            )
        }
    }
}
