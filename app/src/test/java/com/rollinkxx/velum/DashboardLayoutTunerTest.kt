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

/** Distribusi ruang tuner per tema: Obsidian mengisi grafik, console/C memakai tinggi alami. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DashboardLayoutTunerTest {

    private data class Params(val height: Int, val weight: Float)

    private fun graphParams(theme: AppTheme): Params {
        val context = ThemeTestSupport.context(theme)
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        DashboardLayoutTuner.apply(root, theme)
        val params = root.findViewById<View>(R.id.trafficGraph).layoutParams as LinearLayout.LayoutParams
        return Params(params.height, params.weight)
    }

    private fun actionParams(theme: AppTheme): Params {
        val context = ThemeTestSupport.context(theme)
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        DashboardLayoutTuner.apply(root, theme)
        val params = root.findViewById<View>(R.id.actionRow).layoutParams as LinearLayout.LayoutParams
        return Params(params.height, params.weight)
    }

    private fun cardParams(theme: AppTheme): Params {
        val context = ThemeTestSupport.context(theme)
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        DashboardLayoutTuner.apply(root, theme)
        val params = root.findViewById<View>(R.id.cardStack).layoutParams as LinearLayout.LayoutParams
        return Params(params.height, params.weight)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun baselineFollowsTheme() {
        val context = ThemeTestSupport.context(AppTheme.OBSIDIAN)
        val graph60 = (60 * context.resources.displayMetrics.density).toInt()

        assertEquals(Params(0, 1f), graphParams(AppTheme.OBSIDIAN))
        assertEquals(Params(graph60, 0f), graphParams(AppTheme.HARDWARE))
        assertEquals(Params(graph60, 0f), graphParams(AppTheme.FRONT_DEPTH))

        assertEquals(Params(0, 1f), actionParams(AppTheme.HARDWARE))
        assertEquals(Params(0, 1f), actionParams(AppTheme.FRONT_DEPTH))
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, actionParams(AppTheme.OBSIDIAN).height)
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, cardParams(AppTheme.FRONT_DEPTH).height)
        assertEquals(0, cardParams(AppTheme.OBSIDIAN).height)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun compactKeepsGraphAndNaturalCards() {
        val context = ThemeTestSupport.context(AppTheme.FRONT_DEPTH)
        val graph60 = (60 * context.resources.displayMetrics.density).toInt()

        for (theme in AppTheme.entries) {
            assertEquals("grafik $theme", Params(graph60, 0f), graphParams(theme))
            assertEquals(
                "kartu $theme",
                ViewGroup.LayoutParams.WRAP_CONTENT,
                cardParams(theme).height
            )
            assertEquals(
                "aksi $theme",
                ViewGroup.LayoutParams.WRAP_CONTENT,
                actionParams(theme).height
            )
        }
    }
}
