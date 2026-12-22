package com.rollinkxx.velum

import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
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

                pilihTema(scenario, R.string.theme_name_obsidian)
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    assertEquals(AppTheme.OBSIDIAN, prefs.theme)
                    assertEquals("OBSIDIAN", activity.findViewById<TextView>(R.id.themeChip).text.toString())
                    assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.ledgerMeta).visibility)
                    assertEquals(View.GONE, activity.findViewById<View>(R.id.arusRow).visibility)
                    assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.trafficGraph).visibility)
                }

                pilihTema(scenario, R.string.theme_name_front_depth)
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

                pilihTema(scenario, R.string.theme_name_hardware)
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
     * Espresso setelah Activity dibuat ulang; pilihan dialog tetap diklik lewat
     * Espresso di root dialog.
     */
    private fun pilihTema(scenario: ActivityScenario<MainActivity>, label: Int) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        scenario.onActivity { activity ->
            activity.findViewById<TextView>(R.id.themeChip).performClick()
        }
        onView(withText(label)).inRoot(isDialog()).perform(click())
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        scenario.onActivity { }
    }
}
