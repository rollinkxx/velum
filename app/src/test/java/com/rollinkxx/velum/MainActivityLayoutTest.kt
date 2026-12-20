package com.rollinkxx.velum

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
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
    fun dashboardUsesScrollViewWithOneBottomAction() {
        val context = RuntimeEnvironment.getApplication()
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        root.measure(
            View.MeasureSpec.makeMeasureSpec((360 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((640 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)

        assertTrue("root must be a ScrollView", root is ScrollView)
        val scroll = root as ScrollView
        assertTrue("ScrollView must fill the viewport", scroll.isFillViewport)
        assertEquals(View.OVER_SCROLL_NEVER, scroll.overScrollMode)
        val content = requireNotNull(root.findViewById<View>(R.id.content))
        assertNotNull("content container must exist", content)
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
            reset.height >= 28 * context.resources.displayMetrics.density
        )
        val resetParams = reset.layoutParams as android.view.ViewGroup.MarginLayoutParams
        assertTrue(
            "reset must keep at least the old 34dp footprint: ${reset.height + resetParams.bottomMargin}",
            reset.height + resetParams.bottomMargin >= 34 * context.resources.displayMetrics.density
        )

        val quickActions = root.findViewById<View>(R.id.quickActions)
        val quickParams = quickActions.layoutParams as android.view.ViewGroup.MarginLayoutParams
        assertEquals(4 * context.resources.displayMetrics.density, quickParams.bottomMargin.toFloat(), 0.5f)

        val action = root.findViewById<Button>(R.id.action)
        assertNotNull(action)
        assertEquals(context.getString(R.string.btn_connect), action.text.toString())
        assertEquals(context.getString(R.string.ui_power_connect), action.contentDescription.toString())
        assertTrue("action must be visible", action.height > 0)
        assertTrue("action must be at least 44dp", action.height >= 44 * context.resources.displayMetrics.density)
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
        assertTrue(
            "live card must keep its minimum height: ${live.height}",
            live.height >= 128 * context.resources.displayMetrics.density
        )
        val ledger = root.findViewById<View>(R.id.totalCard)
        assertTrue(
            "ledger must keep its minimum height: ${ledger.height}",
            ledger.height >= 84 * context.resources.displayMetrics.density
        )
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
                "${context.resources.getResourceEntryName(id)} must fit content: bottom=${view.bottom}, content=${content.height}",
                view.bottom <= content.height
            )
        }
    }


    @Test
    fun longDiagnosticWrapsAndFitsContent() {
        val context = RuntimeEnvironment.getApplication()
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        val message = root.findViewById<TextView>(R.id.message)
        message.text = "Sambungan ditutup sistem. Periksa Always-on VPN dan blokir koneksi tanpa VPN pada pengaturan VPN, lalu coba lagi."
        root.measure(
            View.MeasureSpec.makeMeasureSpec((360 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((640 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val content = requireNotNull(root.findViewById<View>(R.id.content))

        assertTrue("diagnostic must grow beyond one line: height=${message.height}", message.height > 24 * context.resources.displayMetrics.density)
        assertTrue("diagnostic must fit content: bottom=${message.bottom}, content=${content.height}", message.bottom <= content.height)
    }


    @Test
    fun dashboardScrollsAtTwoHundredPercentFont() {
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
            val content = requireNotNull(root.findViewById<View>(R.id.content))
            assertTrue(
                "content must exceed viewport at 200% font: content=${content.height}, root=${root.height}",
                content.height > root.height
            )
            for (id in listOf(R.id.action, R.id.testAction, R.id.settingsAction, R.id.reset, R.id.version)) {
                val view = root.findViewById<View>(id)
                assertTrue(
                    "${context.resources.getResourceEntryName(id)} must fit content at 200% font: bottom=${view.bottom}, content=${content.height}",
                    view.bottom <= content.height
                )
            }
            val live = root.findViewById<View>(R.id.liveCard)
            val ledger = root.findViewById<View>(R.id.totalCard)
            assertTrue("live card must grow with font", live.height >= 128 * context.resources.displayMetrics.density)
            assertTrue("ledger must grow with font", ledger.height >= 84 * context.resources.displayMetrics.density)
        } finally {
            config.fontScale = 1f
            context.resources.updateConfiguration(config, context.resources.displayMetrics)
        }
    }


    @Test
    fun dashboardScrollsOnShortViewportWithInsets() {
        val context = RuntimeEnvironment.getApplication()
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        val inset = (48 * context.resources.displayMetrics.density).toInt()
        root.setPadding(root.paddingLeft, inset, root.paddingRight, inset)
        root.measure(
            View.MeasureSpec.makeMeasureSpec((360 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((480 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val content = requireNotNull(root.findViewById<View>(R.id.content))
        assertTrue(
            "content must exceed short viewport with insets: content=${content.height}, root=${root.height}",
            content.height > root.height
        )
        for (id in listOf(R.id.action, R.id.testAction, R.id.settingsAction, R.id.reset, R.id.version)) {
            val view = root.findViewById<View>(id)
            assertTrue(
                "${context.resources.getResourceEntryName(id)} must fit content on short viewport: bottom=${view.bottom}, content=${content.height}",
                view.bottom <= content.height
            )
        }
    }


    @Test
    fun ledgerDoesNotOverlapQuickActionsOnTallViewport() {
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
        val ledger = root.findViewById<View>(R.id.totalCard)
        val ledgerBottom = absoluteTop(ledger) + ledger.height
        val quickTop = absoluteTop(root.findViewById<View>(R.id.testAction))
        assertTrue(
            "ledger must not be clipped by quick actions: ledgerBottom=$ledgerBottom, quickTop=$quickTop",
            ledgerBottom <= quickTop
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun liveCardStaysCompactOnTallViewport() {
        val base = RuntimeEnvironment.getApplication()
        val config = android.content.res.Configuration(base.resources.configuration).apply {
            fontScale = 1f
        }
        val context = base.createConfigurationContext(config)
        val density = context.resources.displayMetrics.density
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        root.measure(
            View.MeasureSpec.makeMeasureSpec((360 * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((800 * density).toInt(), View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val live = requireNotNull(root.findViewById<View>(R.id.liveCard)) as ViewGroup
        val graph = requireNotNull(root.findViewById<View>(R.id.trafficGraph))
        val childrenHeight = (0 until live.childCount).sumOf { index ->
            val child = live.getChildAt(index)
            val params = child.layoutParams as ViewGroup.MarginLayoutParams
            child.height + params.topMargin + params.bottomMargin
        }
        val contentHeight = childrenHeight + live.paddingTop + live.paddingBottom
        assertTrue(
            "live card must not reserve dead space: card=${live.height / density}dp, content=${contentHeight / density}dp",
            live.height <= contentHeight + 8 * density
        )
        assertTrue(
            "traffic graph must stay readable: ${graph.height / density}dp",
            graph.height >= 48 * density
        )
    }

    private fun countButtons(view: View): Int {
        val own = if (view is Button) 1 else 0
        if (view !is ViewGroup) return own
        return own + (0 until view.childCount).sumOf { countButtons(view.getChildAt(it)) }
    }
}
