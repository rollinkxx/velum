package com.rollinkxx.velum

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.LinearLayout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivityLayoutTest {

    @Test
    fun dashboardContainsOnePowerActionAndTrafficGraph() {
        val context = RuntimeEnvironment.getApplication()
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)

        assertNotNull(root as? LinearLayout)
        assertFalse(root is ScrollView)
        assertNotNull(root.findViewById<ImageView>(R.id.logo))
        assertNotNull(root.findViewById<TrafficGraphView>(R.id.trafficGraph))
        assertNotNull(root.findViewById<ScrollView>(R.id.dashboardScroll))
        val graph = root.findViewById<TrafficGraphView>(R.id.trafficGraph)
        assertTrue("grafik portrait harus memakai tinggi tetap yang ringkas", graph.layoutParams.height > 0)
        assertTrue("grafik tidak boleh memenuhi sisa layar", graph.layoutParams.height < 140 * context.resources.displayMetrics.density)
        assertNotNull(root.findViewById<Button>(R.id.action))
        assertEquals(1, countButtons(root))
    }

    private fun countButtons(view: View): Int {
        val own = if (view is Button) 1 else 0
        if (view !is ViewGroup) return own
        return own + (0 until view.childCount).sumOf { countButtons(view.getChildAt(it)) }
    }
}
