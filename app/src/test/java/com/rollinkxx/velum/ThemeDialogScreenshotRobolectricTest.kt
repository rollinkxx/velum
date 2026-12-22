package com.rollinkxx.velum

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** Bukti visual dialog pemilih tema pada ketiga tema (artifact `ui-screenshots`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeDialogScreenshotRobolectricTest {

    private var controller: ActivityController<SettingsActivity>? = null

    @After
    fun tearDown() {
        controller?.get()?.finish()
        controller = null
        ThemeController.prefsOverride = null
        SettingsActivity.prefsOverride = null
        SplitTunnelRestart.resetForTest()
    }

    @Test
    fun captureObsidianDialog() = capture(AppTheme.OBSIDIAN)

    @Test
    fun captureHardwareDialog() = capture(AppTheme.HARDWARE)

    @Test
    fun captureFrontDepthDialog() = capture(AppTheme.FRONT_DEPTH)

    private fun capture(theme: AppTheme) {
        val prefs = Prefs.forTest(FakeSharedPreferences())
        prefs.theme = theme
        ThemeController.prefsOverride = prefs
        controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = requireNotNull(controller).get()
        val chip = TextView(activity)
        ThemeController.bindThemeChip(activity, chip)
        chip.performClick()
        shadowOf(activity.mainLooper).idle()

        val dialog = requireNotNull(ShadowDialog.getLatestDialog()) { "dialog tema harus tampil" }
        val decor = requireNotNull(dialog.window).decorView
        val density = activity.resources.displayMetrics.density
        val width = (320 * density).toInt()
        val height = (420 * density).toInt()
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST)
        )
        decor.layout(0, 0, decor.measuredWidth, decor.measuredHeight)
        val bitmap = Bitmap.createBitmap(
            decor.measuredWidth.coerceAtLeast(1),
            decor.measuredHeight.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        decor.draw(Canvas(bitmap))
        val out = File("build/outputs/ui-screenshots").apply { mkdirs() }
        FileOutputStream(File(out, "theme-dialog-${theme.key}.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        dialog.dismiss()
    }
}
