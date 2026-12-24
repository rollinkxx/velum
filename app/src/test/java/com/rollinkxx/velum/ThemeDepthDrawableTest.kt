package com.rollinkxx.velum

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Mengunci tiga lapis bayangan: rim terang, muka, sisi ekstrusi yang berbeda dari muka. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeDepthDrawableTest {

    @Test
    fun coloredButtonsHaveLightRimAndDistinctSide() {
        for (theme in AppTheme.entries) {
            val context = ThemeTestSupport.context(theme)
            val drawable = requireNotNull(context.getDrawable(ThemePalette.of(context).buttonConnected))
            val pixels = render(drawable)
            val rim = pixels[60, 0]
            val face = pixels[60, 30]
            val side = pixels[119, 60]
            assertTrue(
                "$theme: rim harus lebih terang dari muka",
                luminance(rim) > luminance(face)
            )
            // V3-B: sisi ekstrusi adalah warna slab tersendiri (Obsidian lebih terang
            // dari lak gelap), jadi yang diuji adalah perbedaan, bukan arah gelap.
            assertTrue(
                "$theme: sisi ekstrusi harus berbeda dari muka",
                kotlin.math.abs(luminance(side) - luminance(face)) > 8
            )
        }
    }

    @Test
    fun cardsKeepRimAndDerivedSideWithoutNeutralSlab() {
        for (theme in AppTheme.entries) {
            val context = ThemeTestSupport.context(theme)
            val drawable = requireNotNull(context.getDrawable(ThemePalette.of(context).panel))
            val pixels = render(drawable)
            val face = pixels[60, 40]
            val side = pixels[119, 60]
            assertTrue("$theme: muka kartu harus terlihat", Color.alpha(face) > 200)
            assertTrue(
                "$theme: sisi kartu harus lebih gelap dari muka",
                luminance(side) < luminance(face)
            )
        }
    }

    private fun render(drawable: Drawable): IntArray {
        val bitmap = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, 120, 120)
        drawable.draw(Canvas(bitmap))
        val out = IntArray(120 * 120)
        bitmap.getPixels(out, 0, 120, 0, 0, 120, 120)
        return out
    }

    private operator fun IntArray.get(x: Int, y: Int): Int = this[y * 120 + x]

    private fun luminance(color: Int): Int = ColorUtils.calculateLuminance(color).times(255).toInt()
}
