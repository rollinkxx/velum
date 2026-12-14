package com.rollinkxx.velum

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.ScrollView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MainActivityLayoutTest {

    @Test
    fun dashboardContainsOnePowerActionAndTrafficGraph() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)

        assertNotNull(root as? ScrollView)
        assertNotNull(root.findViewById<ImageView>(R.id.logo))
        assertNotNull(root.findViewById<TrafficGraphView>(R.id.trafficGraph))
        assertNotNull(root.findViewById<Button>(R.id.action))
        assertEquals(1, countButtons(root))
    }

    private fun countButtons(view: View): Int {
        val own = if (view is Button) 1 else 0
        if (view !is ViewGroup) return own
        return own + (0 until view.childCount).sumOf { countButtons(view.getChildAt(it)) }
    }
}
