package com.rollinkxx.velum

import android.widget.ListView
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Kontras teks opsi dialog tema, terutama Front Depth yang berlatar terang. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ThemeDialogReadabilityTest {

    @After
    fun tearDown() {
        ThemeController.prefsOverride = null
        SettingsActivity.prefsOverride = null
        SplitTunnelRestart.resetForTest()
    }

    @Test
    fun optionTextMeetsContrastForEveryTheme() {
        for (theme in AppTheme.entries) {
            val prefs = Prefs.forTest(FakeSharedPreferences()).apply { this.theme = theme }
            ThemeController.prefsOverride = prefs
            SettingsActivity.prefsOverride = prefs
            val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
            val activity = controller.get()
            try {
                val chip = TextView(activity)
                ThemeController.bindThemeChip(activity, chip)
                chip.performClick()
                shadowOf(activity.mainLooper).idle()
                val dialog = requireNotNull(ShadowDialog.getLatestDialog()) { "dialog tema harus tampil" }
                val list = requireNotNull(dialog.findViewById<ListView>(androidx.appcompat.R.id.select_dialog_listview))
                val item = list.adapter.getView(0, null, list) as TextView
                val palette = ThemePalette.of(activity)
                assertEquals("warna opsi $theme", palette.text, item.currentTextColor)
                val ratio = contrast(item.currentTextColor, palette.surfaceAlt)
                assertTrue(
                    "kontras opsi $theme harus >=4.5:1, dapat %.2f:1".format(ratio),
                    ratio >= 4.5
                )
                dialog.dismiss()
            } finally {
                activity.finish()
            }
        }
    }

    private fun contrast(foreground: Int, background: Int): Double {
        val a = luminance(foreground)
        val b = luminance(background)
        val lighter = maxOf(a, b)
        val darker = minOf(a, b)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun luminance(color: Int): Double {
        fun channel(value: Int): Double {
            val c = value / 255.0
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(android.graphics.Color.red(color)) +
            0.7152 * channel(android.graphics.Color.green(color)) +
            0.0722 * channel(android.graphics.Color.blue(color))
    }
}
