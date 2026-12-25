package com.rollinkxx.velum

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Distribusi ruang tuner per tema: kartu mengisi layar, aksi tetap kompak. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DashboardLayoutTunerTest {

    private data class Params(val height: Int, val weight: Float)

    private fun params(theme: AppTheme, id: Int): Params {
        val context = ThemeTestSupport.context(theme)
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        DashboardLayoutTuner.apply(root, theme)
        val p = root.findViewById<View>(id).layoutParams as LinearLayout.LayoutParams
        return Params(p.height, p.weight)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun baselineFillsCardsPerTheme() {
        val context = ThemeTestSupport.context(AppTheme.OBSIDIAN)
        val graph60 = (60 * context.resources.displayMetrics.density).toInt()

        assertEquals(Params(0, 1f), params(AppTheme.OBSIDIAN, R.id.trafficGraph))
        assertEquals(Params(graph60, 0f), params(AppTheme.HARDWARE, R.id.trafficGraph))
        assertEquals(Params(0, 1f), params(AppTheme.FRONT_DEPTH, R.id.trafficGraph))

        for (theme in AppTheme.entries) {
            assertEquals("kartu $theme", Params(0, 1f), params(theme, R.id.cardStack))
            assertEquals("live $theme", Params(0, 1f), params(theme, R.id.liveCard))
            assertEquals(
                "aksi $theme",
                Params(ViewGroup.LayoutParams.WRAP_CONTENT, 0f),
                params(theme, R.id.actionRow)
            )
        }

        assertEquals(Params(0, 1f), params(AppTheme.HARDWARE, R.id.telemetryConsole))
        assertEquals(Params(0, 1f), params(AppTheme.HARDWARE, R.id.rxLadder))
        assertEquals(Params(0, 1f), params(AppTheme.HARDWARE, R.id.txLadder))
        assertEquals(
            Params(ViewGroup.LayoutParams.WRAP_CONTENT, 0f),
            params(AppTheme.FRONT_DEPTH, R.id.telemetryConsole)
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun compactKeepsGraphAndNaturalCards() {
        val context = ThemeTestSupport.context(AppTheme.FRONT_DEPTH)
        val graph60 = (60 * context.resources.displayMetrics.density).toInt()
        val ladder10 = (10 * context.resources.displayMetrics.density).toInt()

        for (theme in AppTheme.entries) {
            assertEquals("grafik $theme", Params(graph60, 0f), params(theme, R.id.trafficGraph))
            assertEquals(
                "kartu $theme",
                Params(ViewGroup.LayoutParams.WRAP_CONTENT, 0f),
                params(theme, R.id.cardStack)
            )
            assertEquals(
                "live $theme",
                Params(ViewGroup.LayoutParams.WRAP_CONTENT, 0f),
                params(theme, R.id.liveCard)
            )
            assertEquals(
                "aksi $theme",
                Params(ViewGroup.LayoutParams.WRAP_CONTENT, 0f),
                params(theme, R.id.actionRow)
            )
            assertEquals(
                "console $theme",
                Params(ViewGroup.LayoutParams.WRAP_CONTENT, 0f),
                params(theme, R.id.telemetryConsole)
            )
            assertEquals("ladder $theme", Params(ladder10, 0f), params(theme, R.id.rxLadder))
        }
    }
}
