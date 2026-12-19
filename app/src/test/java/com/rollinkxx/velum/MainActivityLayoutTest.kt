package com.rollinkxx.velum

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivityLayoutTest {

    @Test
    fun dashboardIsFixedPortraitWithOneBottomAction() {
        val context = RuntimeEnvironment.getApplication()
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        root.measure(
            View.MeasureSpec.makeMeasureSpec((360 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((640 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)

        assertNotNull(root as? LinearLayout)
        assertFalse(root is ScrollView)
        assertNotNull(root.findViewById<ImageView>(R.id.logo))
        assertNotNull(root.findViewById<View>(R.id.statusIcon))
        assertNotNull(root.findViewById<TextView>(R.id.statePill))
        assertNotNull(root.findViewById<View>(R.id.cardStack))
        assertNotNull(root.findViewById<View>(R.id.liveCard))
        assertNotNull(root.findViewById<View>(R.id.totalCard))
        assertNotNull(root.findViewById<TextView>(R.id.liveCardTitle))
        assertNotNull(root.findViewById<TextView>(R.id.liveBadge))
        assertNotNull(root.findViewById<TextView>(R.id.rxSpeed))
        assertNotNull(root.findViewById<TextView>(R.id.txSpeed))
        assertNotNull(root.findViewById<TextView>(R.id.rxPeak))
        assertNotNull(root.findViewById<TextView>(R.id.txPeak))
        assertNotNull(root.findViewById<TextView>(R.id.rxAverage))
        assertNotNull(root.findViewById<TextView>(R.id.txAverage))
        assertNotNull(root.findViewById<TextView>(R.id.totalTransfer))
        assertNotNull(root.findViewById<View>(R.id.liveBarDown))
        assertNotNull(root.findViewById<View>(R.id.liveBarUp))
        assertNotNull(root.findViewById<View>(R.id.trafficGraph))
        assertNotNull(root.findViewById<View>(R.id.testAction))
        assertNotNull(root.findViewById<View>(R.id.settingsAction))
        val reset = root.findViewById<TextView>(R.id.reset)
        assertNotNull("reset must have a visible background", reset.background)
        assertTrue(
            "reset must have a usable touch target: height=${reset.height}",
            reset.layoutParams.height >= 28 * context.resources.displayMetrics.density
        )
        val resetParams = reset.layoutParams as android.view.ViewGroup.MarginLayoutParams
        assertEquals(
            "reset must preserve the old 34dp layout footprint",
            34 * context.resources.displayMetrics.density,
            (resetParams.height + resetParams.bottomMargin).toFloat(),
            0.5f
        )
        val quickActions = root.findViewById<View>(R.id.quickActions)
        val quickParams = quickActions.layoutParams as android.view.ViewGroup.MarginLayoutParams
        assertEquals(18 * context.resources.displayMetrics.density, quickParams.bottomMargin.toFloat(), 0.5f)
        assertEquals(22 * context.resources.displayMetrics.density, resetParams.topMargin.toFloat(), 0.5f)

        val action = root.findViewById<Button>(R.id.action)
        assertNotNull(action)
        assertEquals(context.getString(R.string.btn_connect), action.text.toString())
        assertEquals(context.getString(R.string.ui_power_connect), action.contentDescription.toString())
        assertTrue("action must be visible", action.height > 0)
        assertTrue("action must be at least 44dp", action.layoutParams.height >= 44 * context.resources.displayMetrics.density)
        assertEquals(1, countButtons(root))

        val pill = root.findViewById<TextView>(R.id.statePill)
        assertEquals(context.getString(R.string.ui_pill_connect), pill.text.toString())
        assertFalse("state pill must not be clickable", pill.isClickable)
        assertFalse("state pill must not take focus", pill.isFocusable)

        val live = root.findViewById<View>(R.id.liveCard) as ViewGroup
        val bar = root.findViewById<View>(R.id.liveBar)
        assertTrue(
            "rate bar must remain inside live card: bar.bottom=${bar.bottom}, live.height=${live.height}",
            bar.bottom <= live.height
        )
        assertTrue("live card must have useful height", live.height > 0)
        val ledger = root.findViewById<View>(R.id.totalCard)
        val totalRx = root.findViewById<View>(R.id.totalRxValue)
        val totalTx = root.findViewById<View>(R.id.totalTxValue)
        val rxColumn = totalRx.parent as View
        val txColumn = totalTx.parent as View
        assertTrue("DOWNLOAD must be left of UPLOAD in ledger", rxColumn.left < txColumn.left)
        for (id in listOf(
            R.id.totalRxValue, R.id.totalTxValue, R.id.ledgerShare, R.id.ledgerStatus
        )) {
            val view = root.findViewById<View>(id)
            assertTrue(
                "${context.resources.getResourceEntryName(id)} must fit ledger: bottom=${view.bottom}, ledger=${ledger.height}",
                view.bottom <= ledger.height
            )
        }
        for (id in listOf(
            R.id.action, R.id.testAction, R.id.settingsAction, R.id.reset, R.id.version
        )) {
            val view = root.findViewById<View>(id)
            assertTrue(
                "${context.resources.getResourceEntryName(id)} must fit fixed viewport: bottom=${view.bottom}, root=${root.height}",
                view.bottom <= root.height
            )
        }
    }


    @Test
    fun longDiagnosticWrapsAndFitsFixedViewport() {
        val context = RuntimeEnvironment.getApplication()
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        val message = root.findViewById<TextView>(R.id.message)
        message.text = "Sambungan ditutup sistem. Periksa Always-on VPN dan blokir koneksi tanpa VPN pada pengaturan VPN, lalu coba lagi."
        root.measure(
            View.MeasureSpec.makeMeasureSpec((360 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((640 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)

        assertTrue("diagnostic must grow beyond one line: height=${message.height}", message.height > 24 * context.resources.displayMetrics.density)
        assertTrue("diagnostic must fit viewport: bottom=${message.bottom}, root=${root.height}", message.bottom <= root.height)
    }


    @Test
    fun dashboardFitsAtTwoHundredPercentFont() {
        val context = RuntimeEnvironment.getApplication()
        val config = android.content.res.Configuration(context.resources.configuration)
        config.fontScale = 2f
        context.resources.updateConfiguration(config, context.resources.displayMetrics)
        try {
            val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
            root.measure(
                View.MeasureSpec.makeMeasureSpec((360 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec((640 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
            for (id in listOf(R.id.action, R.id.testAction, R.id.settingsAction, R.id.reset, R.id.version)) {
                val view = root.findViewById<View>(id)
                assertTrue(
                    "${context.resources.getResourceEntryName(id)} must fit 200% font viewport: bottom=${view.bottom}, root=${root.height}",
                    view.bottom <= root.height
                )
            }
        } finally {
            config.fontScale = 1f
            context.resources.updateConfiguration(config, context.resources.displayMetrics)
        }
    }


    @Test
    fun quickActionSpacingIsSymmetricOnTallViewport() {
        val context = RuntimeEnvironment.getApplication()
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        root.measure(
            View.MeasureSpec.makeMeasureSpec((360 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((800 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        fun absoluteTop(view: View): Int {
            var top = 0
            var current: View? = view
            while (current != null && current !== root) {
                top += current.top
                current = current.parent as? View
            }
            return top
        }
        val ledgerBottom = absoluteTop(root.findViewById<View>(R.id.totalCard)) +
            root.findViewById<View>(R.id.totalCard).height
        val quickTop = absoluteTop(root.findViewById<View>(R.id.quickActions))
        val quickBottom = quickTop + root.findViewById<View>(R.id.quickActions).height
        val resetTop = absoluteTop(root.findViewById<View>(R.id.reset))
        val topGap = quickTop - ledgerBottom
        val bottomGap = resetTop - quickBottom
        assertTrue(
            "quick action spacing must be symmetric: top=$topGap, bottom=$bottomGap",
            kotlin.math.abs(topGap - bottomGap) <= 1 * context.resources.displayMetrics.density
        )
    }

    private fun countButtons(view: View): Int {
        val own = if (view is Button) 1 else 0
        if (view !is ViewGroup) return own
        return own + (0 until view.childCount).sumOf { countButtons(view.getChildAt(it)) }
    }
}
