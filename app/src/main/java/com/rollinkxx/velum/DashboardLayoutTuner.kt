package com.rollinkxx.velum

import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Space
import kotlin.math.roundToInt

/**
 * Memilih distribusi tinggi dashboard sesuai docs/layout-contract.md.
 *
 * Mode baseline (layar >=780dp, font <=1.15) membuat kartu mengisi sisa layar:
 * `cardStack` 0dp + weight=1, `liveCard` 0dp + weight=1, dan grafik (Obsidian,
 * Front Depth) atau VU ladder (Hardware) menyerap kelebihan tinggi di dalam
 * kartu. Baris aksi selalu wrap_content supaya tombol Putuskan tetap kompak.
 *
 * Mode kompak memakai tinggi alami dan ScrollView agar teks besar tidak terpotong.
 */
internal data class DashboardLayoutPlan(
    val cardHeight: Int,
    val cardWeight: Float,
    val liveHeight: Int,
    val liveWeight: Float,
    val graphHeight: Int,
    val graphWeight: Float,
    val actionHeight: Int,
    val actionWeight: Float,
    val spaceWeight: Float,
    val consoleHeight: Int,
    val consoleWeight: Float
)

internal object DashboardLayoutTuner {

    // 780dp memberi margin agar konten baseline (fixed top ~390dp + kartu 376dp)
    // tidak terpotong pada layar 700-779dp; rentang itu memakai mode kompak.
    private const val TALL_SCREEN_DP = 780
    private const val MAX_BASELINE_FONT_SCALE = 1.15f
    private const val COMPACT_GRAPH_HEIGHT_DP = 60
    private const val LADDER_HEIGHT_DP = 10

    /**
     * Perencanaan murni (tanpa View) supaya invarian tiap tema bisa diuji di JVM.
     * Semua tema baseline mengisi kartu; grafik mengisi sisa untuk Obsidian dan
     * Front Depth, sedangkan Hardware mengisi VU ladder + LCD.
     */
    fun plan(theme: AppTheme, screenHeightDp: Int, fontScale: Float, density: Float): DashboardLayoutPlan {
        val baseline = screenHeightDp >= TALL_SCREEN_DP && fontScale <= MAX_BASELINE_FONT_SCALE
        val stretchGraph = baseline && theme != AppTheme.HARDWARE
        val fillConsole = baseline && theme == AppTheme.HARDWARE
        return DashboardLayoutPlan(
            cardHeight = if (baseline) 0 else ViewGroup.LayoutParams.WRAP_CONTENT,
            cardWeight = if (baseline) 1f else 0f,
            liveHeight = if (baseline) 0 else ViewGroup.LayoutParams.WRAP_CONTENT,
            liveWeight = if (baseline) 1f else 0f,
            graphHeight = if (stretchGraph) 0 else (COMPACT_GRAPH_HEIGHT_DP * density + 0.5f).toInt(),
            graphWeight = if (stretchGraph) 1f else 0f,
            actionHeight = ViewGroup.LayoutParams.WRAP_CONTENT,
            actionWeight = 0f,
            spaceWeight = 0f,
            consoleHeight = if (fillConsole) 0 else ViewGroup.LayoutParams.WRAP_CONTENT,
            consoleWeight = if (fillConsole) 1f else 0f
        )
    }

    fun apply(root: View, theme: AppTheme = AppTheme.OBSIDIAN) {
        val content = root.findViewById<ViewGroup>(R.id.content) ?: return
        val cardStack = root.findViewById<View>(R.id.cardStack) ?: return
        val liveCard = root.findViewById<View>(R.id.liveCard) ?: return
        val graph = root.findViewById<View>(R.id.trafficGraph) ?: return
        val actionRow = root.findViewById<View>(R.id.actionRow)
        val console = root.findViewById<View>(R.id.telemetryConsole)
        val density = root.resources.displayMetrics.density
        val plan = plan(
            theme,
            root.resources.configuration.screenHeightDp,
            root.resources.configuration.fontScale,
            density
        )

        val cardParams = cardStack.layoutParams as LinearLayout.LayoutParams
        cardParams.height = plan.cardHeight
        cardParams.weight = plan.cardWeight
        cardStack.layoutParams = cardParams

        val liveParams = liveCard.layoutParams as LinearLayout.LayoutParams
        liveParams.height = plan.liveHeight
        liveParams.weight = plan.liveWeight
        liveCard.layoutParams = liveParams

        val graphParams = graph.layoutParams as LinearLayout.LayoutParams
        graphParams.height = plan.graphHeight
        graphParams.weight = plan.graphWeight
        graph.layoutParams = graphParams

        actionRow?.let { row ->
            val params = row.layoutParams as? LinearLayout.LayoutParams ?: return@let
            params.height = plan.actionHeight
            params.weight = plan.actionWeight
            row.layoutParams = params
        }

        // V3-B: baseline memakai tinggi tema (56/60/58dp); mode kompak dibatasi
        // 52dp agar tombol tetap ringkas di layar pendek / font besar.
        val baseline = plan.cardWeight > 0f
        val actionMin = resolveDimension(root, R.attr.velumActionMin)
        val effectiveMin = if (baseline) actionMin else minOf(actionMin, (52 * density).roundToInt())
        actionRow?.minimumHeight = effectiveMin
        root.findViewById<View>(R.id.action)?.minimumHeight = effectiveMin

        console?.let { view ->
            val params = view.layoutParams as? LinearLayout.LayoutParams ?: return@let
            params.height = plan.consoleHeight
            params.weight = plan.consoleWeight
            view.layoutParams = params
        }
        val ladderHeight = if (plan.consoleWeight > 0f) 0 else (LADDER_HEIGHT_DP * density + 0.5f).toInt()
        listOf(R.id.rxLadder, R.id.txLadder).forEach { id ->
            root.findViewById<View>(id)?.let { ladder ->
                val params = ladder.layoutParams as? LinearLayout.LayoutParams ?: return@let
                params.height = ladderHeight
                params.weight = plan.consoleWeight
                ladder.layoutParams = params
            }
        }

        for (index in 0 until content.childCount) {
            val child = content.getChildAt(index)
            if (child is Space) {
                val params = child.layoutParams as? LinearLayout.LayoutParams ?: continue
                if (params.height == 0) {
                    params.weight = plan.spaceWeight
                    child.layoutParams = params
                }
            }
        }
    }

    private fun resolveDimension(root: View, attr: Int): Int {
        val value = TypedValue()
        if (!root.context.theme.resolveAttribute(attr, value, true)) return 0
        return TypedValue.complexToDimensionPixelSize(value.data, root.resources.displayMetrics)
    }
}
