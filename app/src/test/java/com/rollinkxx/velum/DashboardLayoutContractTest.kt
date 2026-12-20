package com.rollinkxx.velum

import android.content.Context
import android.content.res.Configuration
import android.view.LayoutInflater
import android.view.View
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Menegakkan docs/layout-contract.md dengan baseline visual v1.0.32.
 * Tabel pengukuran dimuat di pesan kegagalan agar angka terlihat di laporan CI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DashboardLayoutContractTest {

    private data class Metrics(
        val label: String,
        val fontScale: Float,
        val widthDp: Int,
        val heightDp: Int,
        val rootPx: Int,
        val contentPx: Int,
        val livePx: Int,
        val graphPx: Int,
        val ledgerPx: Int,
        val gapPx: Int,
        val clipped: List<String>
    ) {
        fun row(density: Float): String = "%-9s font=%.1f live=%3ddp graph=%3ddp ledger=%2ddp gap=%3ddp content=%3ddp root=%3ddp clip=%s"
            .format(
                label,
                fontScale,
                (livePx / density).toInt(),
                (graphPx / density).toInt(),
                (ledgerPx / density).toInt(),
                (gapPx / density).toInt(),
                (contentPx / density).toInt(),
                (rootPx / density).toInt(),
                if (clipped.isEmpty()) "no" else clipped.joinToString(",")
            )
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun contract360x640() = verify("360x640")

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun contract360x800() = verify("360x800")

    @Test
    @Config(qualifiers = "w393dp-h873dp")
    fun contract393x873() = verify("393x873")

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun contract412x915() = verify("412x915")

    private fun verify(label: String) {
        val base = RuntimeEnvironment.getApplication()
        val density = base.resources.displayMetrics.density
        val rows = listOf(1.0f, 1.3f, 2.0f).map { font -> measure(base, label, font) }
        val failures = mutableListOf<String>()

        rows.forEach { m ->
            val tall = m.heightDp >= 700
            if (tall && m.fontScale == 1.0f) {
                if (m.livePx < 272 * density || m.livePx > 304 * density) {
                    failures += "${m.label} font1.0: live harus 288dp +/-16, dapat ${(m.livePx / density).toInt()}dp"
                }
                if (m.graphPx < 150 * density) {
                    failures += "${m.label} font1.0: graph harus >=150dp, dapat ${(m.graphPx / density).toInt()}dp"
                }
                val budget = baselineGapDp(m.widthDp, m.heightDp) + 16
                if (m.gapPx > budget * density) {
                    failures += "${m.label} font1.0: gap ledger-ke-quick harus <=${budget}dp, dapat ${(m.gapPx / density).toInt()}dp"
                }
            }
            if (m.fontScale >= 1.3f || !tall) {
                if (m.graphPx < 48 * density) {
                    failures += "${m.label} font${m.fontScale}: graph harus >=48dp, dapat ${(m.graphPx / density).toInt()}dp"
                }
            }
            if (m.clipped.isNotEmpty()) {
                failures += "${m.label} font${m.fontScale}: kontrol terpotong: ${m.clipped.joinToString(",")}"
            }
        }

        val table = rows.joinToString("\n") { it.row(density) }
        assertTrue(
            "Kontrak layout gagal (baseline v1.0.32):\n$table\n${failures.joinToString("\n")}",
            failures.isEmpty()
        )
    }

    private fun baselineGapDp(width: Int, height: Int): Int = when {
        width == 360 && height == 800 -> 36
        width == 393 && height == 873 -> 109
        width == 412 && height == 915 -> 151
        else -> 36
    }

    private fun measure(base: Context, label: String, fontScale: Float): Metrics {
        val config = Configuration(base.resources.configuration).apply { this.fontScale = fontScale }
        val context = base.createConfigurationContext(config)
        val density = context.resources.displayMetrics.density
        val widthDp = context.resources.configuration.screenWidthDp
        val heightDp = context.resources.configuration.screenHeightDp
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        root.measure(
            View.MeasureSpec.makeMeasureSpec((widthDp * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((heightDp * density).toInt(), View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)

        val content = requireNotNull(root.findViewById<View>(R.id.content))
        val live = requireNotNull(root.findViewById<View>(R.id.liveCard))
        val graph = requireNotNull(root.findViewById<View>(R.id.trafficGraph))
        val ledger = requireNotNull(root.findViewById<View>(R.id.totalCard))
        val quick = requireNotNull(root.findViewById<View>(R.id.quickActions))

        val clipped = listOf(
            R.id.action to "action",
            R.id.testAction to "testAction",
            R.id.settingsAction to "settingsAction",
            R.id.reset to "reset",
            R.id.version to "version"
        ).mapNotNull { (id, name) ->
            val view = root.findViewById<View>(id) ?: return@mapNotNull null
            if (topWithin(view, content) + view.height > content.height + 1) name else null
        }

        val gap = topWithin(quick, content) - (topWithin(ledger, content) + ledger.height)
        return Metrics(
            label = label,
            fontScale = fontScale,
            widthDp = widthDp,
            heightDp = heightDp,
            rootPx = root.height,
            contentPx = content.height,
            livePx = live.height,
            graphPx = graph.height,
            ledgerPx = ledger.height,
            gapPx = gap,
            clipped = clipped
        )
    }

    private fun topWithin(view: View, ancestor: View): Int {
        var top = 0
        var current: View? = view
        while (current != null && current !== ancestor) {
            top += current.top
            current = current.parent as? View
        }
        return top
    }
}
