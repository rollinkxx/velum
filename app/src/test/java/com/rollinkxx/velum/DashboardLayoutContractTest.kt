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
 *
 * Font scale diatur lewat updateConfiguration + scaledDensity karena Robolectric
 * tidak selalu memperbarui scaledDensity dari Configuration.fontScale saja.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DashboardLayoutContractTest {

    private data class Metrics(
        val label: String,
        val fontScale: Float,
        val effectiveFont: Float,
        val livePx: Int,
        val graphPx: Int,
        val ledgerPx: Int,
        val gapPx: Int,
        val contentPx: Int,
        val rootPx: Int,
        val clipped: List<String>
    ) {
        fun row(density: Float): String = "%-9s font=%.1f eff=%.2f live=%3ddp graph=%3ddp ledger=%2ddp gap=%3ddp content=%3ddp root=%3ddp clip=%s"
            .format(
                label,
                fontScale,
                effectiveFont,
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
    fun c360x640f10() = verify("360x640", 360, 640, 1.0f)

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun c360x640f13() = verify("360x640", 360, 640, 1.3f)

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun c360x640f20() = verify("360x640", 360, 640, 2.0f)

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun c360x800f10() = verify("360x800", 360, 800, 1.0f)

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun c360x800f13() = verify("360x800", 360, 800, 1.3f)

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun c360x800f20() = verify("360x800", 360, 800, 2.0f)

    @Test
    @Config(qualifiers = "w393dp-h873dp")
    fun c393x873f10() = verify("393x873", 393, 873, 1.0f)

    @Test
    @Config(qualifiers = "w393dp-h873dp")
    fun c393x873f13() = verify("393x873", 393, 873, 1.3f)

    @Test
    @Config(qualifiers = "w393dp-h873dp")
    fun c393x873f20() = verify("393x873", 393, 873, 2.0f)

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun c412x915f10() = verify("412x915", 412, 915, 1.0f)

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun c412x915f13() = verify("412x915", 412, 915, 1.3f)

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun c412x915f20() = verify("412x915", 412, 915, 2.0f)

    private fun verify(label: String, widthDp: Int, heightDp: Int, fontScale: Float) {
        val context = RuntimeEnvironment.getApplication()
        val res = context.resources
        val originalConfig = Configuration(res.configuration)
        val originalScaled = res.displayMetrics.scaledDensity
        val metrics: Metrics
        try {
            val config = Configuration(originalConfig).apply { this.fontScale = fontScale }
            res.updateConfiguration(config, res.displayMetrics)
            res.displayMetrics.scaledDensity = res.displayMetrics.density * fontScale
            metrics = measure(context, label, widthDp, heightDp, fontScale)
        } finally {
            res.updateConfiguration(originalConfig, res.displayMetrics)
            res.displayMetrics.scaledDensity = originalScaled
        }

        val failures = mutableListOf<String>()
        val tall = heightDp >= 700
        val density = context.resources.displayMetrics.density
        if (tall && fontScale == 1.0f) {
            if (metrics.livePx < 272 * density || metrics.livePx > 304 * density) {
                failures += "${label} font1.0: live harus 288dp +/-16, dapat ${(metrics.livePx / density).toInt()}dp"
            }
            if (metrics.graphPx < 150 * density) {
                failures += "${label} font1.0: graph harus >=150dp, dapat ${(metrics.graphPx / density).toInt()}dp"
            }
            val budget = baselineGapDp(widthDp, heightDp) + 32
            if (metrics.gapPx > budget * density) {
                failures += "${label} font1.0: gap ledger-ke-quick harus <=${budget}dp, dapat ${(metrics.gapPx / density).toInt()}dp"
            }
        }
        if (fontScale >= 1.3f || !tall) {
            if (metrics.graphPx < 48 * density) {
                failures += "${label} font${fontScale}: graph harus >=48dp, dapat ${(metrics.graphPx / density).toInt()}dp"
            }
        }
        if (metrics.clipped.isNotEmpty()) {
            failures += "${label} font${fontScale}: kontrol terpotong: ${metrics.clipped.joinToString(",")}"
        }

        assertTrue(
            "Kontrak layout gagal (baseline v1.0.32):\n${metrics.row(density)}\n${failures.joinToString("\n")}",
            failures.isEmpty()
        )
    }

    private fun measure(context: Context, label: String, widthDp: Int, heightDp: Int, fontScale: Float): Metrics {
        val density = context.resources.displayMetrics.density
        val effectiveFont = context.resources.displayMetrics.scaledDensity / density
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
            effectiveFont = effectiveFont,
            livePx = live.height,
            graphPx = graph.height,
            ledgerPx = ledger.height,
            gapPx = gap,
            contentPx = content.height,
            rootPx = root.height,
            clipped = clipped
        )
    }

    private fun baselineGapDp(width: Int, height: Int): Int = when {
        width == 360 && height == 800 -> 36
        width == 393 && height == 873 -> 109
        width == 412 && height == 915 -> 151
        else -> 36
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
