package com.rollinkxx.velum

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun dashboardContainsOneBottomPowerActionLiveAndTotalCards() {
        val context = RuntimeEnvironment.getApplication()
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)

        assertNotNull(root as? LinearLayout)
        assertFalse(root is ScrollView)
        assertNotNull(root.findViewById<ImageView>(R.id.logo))
        assertNotNull(root.findViewById<ScrollView>(R.id.dashboardScroll))
        assertNotNull(root.findViewById<View>(R.id.cardStack))
        assertNotNull(root.findViewById<View>(R.id.liveCard))
        assertNotNull(root.findViewById<View>(R.id.totalCard))
        assertNotNull(root.findViewById<TextView>(R.id.liveBadge))
        assertNotNull(root.findViewById<TextView>(R.id.rxSpeed))
        assertNotNull(root.findViewById<TextView>(R.id.txSpeed))
        assertNotNull(root.findViewById<TextView>(R.id.rxTotal))
        assertNotNull(root.findViewById<TextView>(R.id.txTotal))
        assertNotNull(root.findViewById<TextView>(R.id.totalTransfer))
        assertNotNull(root.findViewById<View>(R.id.liveBarDown))
        assertNotNull(root.findViewById<View>(R.id.liveBarUp))
        assertNotNull(root.findViewById<TextView>(R.id.statusDot))
        val action = root.findViewById<Button>(R.id.action)
        assertNotNull(action)
        assertEquals(1, countButtons(root))
        assertTrue("power control must be at least 72dp", action.layoutParams.height >= 72 * context.resources.displayMetrics.density)
    }

    private fun countButtons(view: View): Int {
        val own = if (view is Button) 1 else 0
        if (view !is ViewGroup) return own
        return own + (0 until view.childCount).sumOf { countButtons(view.getChildAt(it)) }
    }
}
