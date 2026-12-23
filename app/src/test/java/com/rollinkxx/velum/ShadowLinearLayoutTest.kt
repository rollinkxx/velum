package com.rollinkxx.velum

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.LinearLayout
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ShadowLinearLayoutTest {

    @Test
    fun bitmapShadowIsOffsetToRightAndBottomOfFace() {
        val context = ThemeTestSupport.context(AppTheme.HARDWARE)
        val host = ShadowLinearLayout(context).apply { setBackgroundColor(Color.WHITE) }
        val child = View(context).apply {
            id = R.id.liveCard
            setBackgroundColor(Color.RED)
        }
        host.addView(child, LinearLayout.LayoutParams(100, 80))
        host.bindShadows(ThemePalette.of(context), listOf(R.id.liveCard to ShadowKind.CARD))
        host.measure(
            View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY)
        )
        host.layout(0, 0, 300, 300)
        val bitmap = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        host.draw(Canvas(bitmap))

        val shadow = Color.luminance(bitmap.getPixel(110, 40))
        val background = Color.luminance(bitmap.getPixel(170, 40))
        assertTrue("bayangan kanan harus lebih gelap: $shadow vs $background", shadow < background - 0.10f)
        val bottomShadow = Color.luminance(bitmap.getPixel(50, 100))
        val bottomBackground = Color.luminance(bitmap.getPixel(50, 160))
        assertTrue("bayangan bawah harus lebih gelap", bottomShadow < bottomBackground - 0.10f)
    }
}
