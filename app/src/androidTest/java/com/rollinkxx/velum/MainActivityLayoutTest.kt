package com.rollinkxx.velum

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.ScrollView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regresi aksesibilitas: layar utama dulu tidak bisa digulir, sehingga pada font
 * scale 200% baris bawah (endpoint, salin diagnostik) tidak terjangkau. Tes ini
 * meng-inflate layout dengan konfigurasi font besar dan memastikan isi benar-benar
 * bisa digulir, tanpa meluncurkan Activity (tidak butuh Prefs/keystore).
 */
@RunWith(AndroidJUnit4::class)
class MainActivityLayoutTest {
    private val base = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun largeFontMakesContentScrollable() {
        val config = Configuration(base.resources.configuration).apply {
            fontScale = 2f
            screenWidthDp = 320
            screenHeightDp = 480
        }
        val themed = ContextThemeWrapper(
            base.createConfigurationContext(config),
            R.style.Theme_Velum
        )
        val root = LayoutInflater.from(themed).inflate(R.layout.activity_main, null)
        val scroll = root.findViewById<ScrollView>(R.id.contentScroll)
        assertNotNull("contentScroll harus ada", scroll)

        val density = base.resources.displayMetrics.density
        val width = (320 * density).toInt()
        val height = (480 * density).toInt()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)

        assertTrue(
            "pada font 200% isi layar utama harus bisa digulir, bukan terpotong",
            scroll.canScrollVertically(1)
        )
    }
}
