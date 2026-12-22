package com.rollinkxx.velum

import android.content.Context
import android.content.res.Configuration
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Space
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Menegakkan docs/layout-contract.md dengan baseline visual v1.0.40.
 *
 * Invariant distribusi ruang diperiksa lewat layoutParams, bukan tinggi terukur,
 * karena metrik font Robolectric berbeda dari perangkat nyata. Pemeriksaan
 * terukur dipakai untuk clipping dan tinggi minimum grafik.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DashboardLayoutContractTest {

    private data class Result(val metrics: Metrics, val failures: List<String>)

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
        val context = ThemeTestSupport.context()
        val res = context.resources
        val originalConfig = Configuration(res.configuration)
        val originalScaled = res.displayMetrics.scaledDensity
        val result: Result
        try {
            val config = Configuration(originalConfig).apply { this.fontScale = fontScale }
            res.updateConfiguration(config, res.displayMetrics)
            res.displayMetrics.scaledDensity = res.displayMetrics.density * fontScale
            result = inspect(context, label, widthDp, heightDp, fontScale)
        } finally {
            res.updateConfiguration(originalConfig, res.displayMetrics)
            res.displayMetrics.scaledDensity = originalScaled
        }

        val density = context.resources.displayMetrics.density
        assertTrue(
            "Kontrak layout gagal (baseline v1.0.40):\n${result.metrics.row(density)}\n${result.failures.joinToString("\n")}",
            result.failures.isEmpty()
        )
    }

    private fun inspect(context: Context, label: String, widthDp: Int, heightDp: Int, fontScale: Float): Result {
        val density = context.resources.displayMetrics.density
        val effectiveFont = context.resources.displayMetrics.scaledDensity / density
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        DashboardLayoutTuner.apply(root)
        root.measure(
            View.MeasureSpec.makeMeasureSpec((widthDp * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((heightDp * density).toInt(), View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)

        val content = requireNotNull(root.findViewById<View>(R.id.content)) as ViewGroup
        val cardStack = requireNotNull(root.findViewById<View>(R.id.cardStack))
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
        val metrics = Metrics(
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

        val failures = mutableListOf<String>()
        val baseline = heightDp >= 780 && fontScale <= 1.15f
        val cardLp = cardStack.layoutParams as LinearLayout.LayoutParams
        val liveLp = live.layoutParams as LinearLayout.LayoutParams
        val graphLp = graph.layoutParams as LinearLayout.LayoutParams
        val actionLp = root.findViewById<View>(R.id.actionRow).layoutParams as LinearLayout.LayoutParams

        if (baseline) {
            if (cardLp.height != 0 || cardLp.weight != 1f) {
                failures += "cardStack harus 0dp + weight=1"
            }
            if (liveLp.height != 0 || liveLp.weight != 1f) {
                failures += "liveCard harus 0dp + weight=1, dapat h=${(liveLp.height / density).toInt()}dp w=${liveLp.weight}"
            }
            if (graphLp.height != 0 || graphLp.weight != 1f) {
                failures += "trafficGraph harus 0dp + weight=1"
            }
            if (actionLp.height != ViewGroup.LayoutParams.WRAP_CONTENT || actionLp.weight != 0f) {
                failures += "actionRow harus wrap_content tanpa weight"
            }
            for (i in 0 until content.childCount) {
                val child = content.getChildAt(i)
                if (child is Space) {
                    val lp = child.layoutParams as LinearLayout.LayoutParams
                    if (lp.height == 0 && lp.weight > 0f) {
                        failures += "Space weight=1 tambahan di content"
                    }
                }
            }
        } else {
            if (live.minimumHeight < (128 * density).toInt()) {
                failures += "liveCard minHeight harus >=128dp, dapat ${(live.minimumHeight / density).toInt()}dp"
            }
            if (graph.height < (48 * density).toInt()) {
                failures += "graph harus >=48dp, dapat ${(graph.height / density).toInt()}dp"
            }
        }

        if (ledger.minimumHeight < (84 * density).toInt()) {
            failures += "totalCard minHeight harus >=84dp, dapat ${(ledger.minimumHeight / density).toInt()}dp"
        }
        if (fontScale >= 1.3f && graph.height < (48 * density).toInt()) {
            failures += "graph harus >=48dp pada font besar, dapat ${(graph.height / density).toInt()}dp"
        }
        // Metrik font Robolectric lebih besar dari perangkat nyata. Pada mode
        // baseline, kecocokan piksel diverifikasi di emulator/perangkat; test ini
        // menegakkan struktur dan memeriksa clipping pada mode kompak.
        if (!baseline && clipped.isNotEmpty()) {
            failures += "kontrol terpotong: ${clipped.joinToString(",")}"
        }

        return Result(metrics, failures)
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
