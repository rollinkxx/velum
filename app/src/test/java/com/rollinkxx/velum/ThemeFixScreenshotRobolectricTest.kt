package com.rollinkxx.velum

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.LayoutInflater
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

/** Bukti visual dialog tema dan chip untuk perbaikan v1.0.44. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeFixScreenshotRobolectricTest {

    private var settingsController: ActivityController<SettingsActivity>? = null

    @After
    fun tearDown() {
        settingsController?.get()?.finish()
        settingsController = null
        ThemeController.prefsOverride = null
        SettingsActivity.prefsOverride = null
        SplitTunnelRestart.resetForTest()
    }

    @Test
    fun captureObsidian() = captureTheme(AppTheme.OBSIDIAN)

    @Test
    fun captureHardware() = captureTheme(AppTheme.HARDWARE)

    @Test
    fun captureFrontDepth() = captureTheme(AppTheme.FRONT_DEPTH)

    private fun captureTheme(theme: AppTheme) {
        captureDialogOverDashboard(theme, 360, 800, 1.0f)
        captureChip(theme, 360, 640, 1.0f)
        captureChip(theme, 360, 800, 1.3f)
    }

    private fun captureDialogOverDashboard(
        theme: AppTheme,
        widthDp: Int,
        heightDp: Int,
        fontScale: Float
    ) {
        val activityBitmap = renderDashboard(theme, widthDp, heightDp, fontScale)
        val prefs = Prefs.forTest(FakeSharedPreferences()).apply { this.theme = theme }
        ThemeController.prefsOverride = prefs
        SettingsActivity.prefsOverride = prefs
        settingsController = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = requireNotNull(settingsController).get()
        val chip = TextView(activity)
        ThemeController.bindThemeChip(activity, chip)
        chip.performClick()
        shadowOf(activity.mainLooper).idle()

        val dialog = requireNotNull(ShadowDialog.getLatestDialog()) { "dialog tema harus tampil" }
        val decor = requireNotNull(dialog.window).decorView
        val density = activity.resources.displayMetrics.density
        decor.measure(
            View.MeasureSpec.makeMeasureSpec((320 * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((420 * density).toInt(), View.MeasureSpec.AT_MOST)
        )
        decor.layout(0, 0, decor.measuredWidth, decor.measuredHeight)
        val dialogBitmap = Bitmap.createBitmap(
            decor.measuredWidth.coerceAtLeast(1),
            decor.measuredHeight.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        decor.draw(Canvas(dialogBitmap))

        val full = activityBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(full)
        canvas.drawRect(
            0f,
            0f,
            full.width.toFloat(),
            full.height.toFloat(),
            Paint().apply { color = Color.argb(120, 0, 0, 0) }
        )
        canvas.drawBitmap(
            dialogBitmap,
            (full.width - dialogBitmap.width) / 2f,
            (full.height - dialogBitmap.height) / 2f,
            null
        )
        write(full, "theme-dialog-${theme.key}-${widthDp}x${heightDp}-f${fontScale}.png")
        dialog.dismiss()
    }

    private fun captureChip(
        theme: AppTheme,
        widthDp: Int,
        heightDp: Int,
        fontScale: Float
    ) {
        write(renderDashboard(theme, widthDp, heightDp, fontScale), "theme-chip-${theme.key}-${widthDp}x${heightDp}-f$fontScale.png")
    }

    private fun renderDashboard(
        theme: AppTheme,
        widthDp: Int,
        heightDp: Int,
        fontScale: Float
    ): Bitmap {
        val context = ThemeTestSupport.context(theme)
        val res = context.resources
        val original = Configuration(res.configuration)
        val originalScaled = res.displayMetrics.scaledDensity
        val config = Configuration(original).apply {
            this.fontScale = fontScale
            screenWidthDp = widthDp
            screenHeightDp = heightDp
        }
        res.updateConfiguration(config, res.displayMetrics)
        res.displayMetrics.scaledDensity = res.displayMetrics.density * fontScale
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        ThemeController.applyDashboard(root, ThemePalette.of(context))
        val width = (widthDp * res.displayMetrics.density).toInt()
        val height = (heightDp * res.displayMetrics.density).toInt()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        res.updateConfiguration(original, res.displayMetrics)
        res.displayMetrics.scaledDensity = originalScaled
        return bitmap
    }

    private fun write(bitmap: Bitmap, name: String) {
        val out = File("build/outputs/ui-screenshots").apply { mkdirs() }
        FileOutputStream(File(out, name)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
