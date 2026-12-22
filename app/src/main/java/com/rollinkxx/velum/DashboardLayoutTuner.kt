package com.rollinkxx.velum

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Space

/**
 * Memilih distribusi tinggi dashboard sesuai docs/layout-contract.md.
 *
 * Mode baseline (layar >=780dp, font <=1.15) mengikuti struktur v1.0.32:
 * cardStack 0dp + weight=1 dan liveCard mengisi sisa kartu.
 * Di luar itu dipakai mode kompak: kartu wrap_content dan ScrollView yang
 * menggulir agar teks besar tidak terpotong.
 *
 * Tema memakai aturan berbeda:
 * - Obsidian Protocol: liveCard 288dp, grafik `0dp + weight=1` (pola v1.0.35).
 * - Hardware: VU ladder + LCD; kelebihan tinggi diserap baris aksi supaya
 *   celah bawah kartu PEMAKAIAN DATA tetap ~9dp.
 * - Front Depth: grafik garis 60dp + dua chip UNDUH/UNGGAH; kelebihan tinggi
 *   juga diserap baris aksi.
 */
internal data class DashboardLayoutPlan(
    val cardHeight: Int,
    val cardWeight: Float,
    val liveHeight: Int,
    val graphHeight: Int,
    val graphWeight: Float,
    val actionHeight: Int,
    val actionWeight: Float,
    val spaceWeight: Float
)

internal object DashboardLayoutTuner {

    // 780dp memberi margin agar konten baseline (fixed top ~390dp + kartu 376dp)
    // tidak terpotong pada layar 700-779dp; rentang itu memakai mode kompak.
    private const val TALL_SCREEN_DP = 780
    private const val MAX_BASELINE_FONT_SCALE = 1.15f
    private const val TALL_LIVE_HEIGHT_DP = 288
    private const val COMPACT_GRAPH_HEIGHT_DP = 60

    /**
     * Perencanaan murni (tanpa View) supaya invarian tiap tema bisa diuji di JVM.
     * Grafik Obsidian mengisi sisa liveCard; grafik Front Depth tetap 60dp karena
     * liveCard-nya wrap_content, sedangkan Hardware tidak memakai grafik garis.
     */
    fun plan(theme: AppTheme, screenHeightDp: Int, fontScale: Float, density: Float): DashboardLayoutPlan {
        val baseline = screenHeightDp >= TALL_SCREEN_DP && fontScale <= MAX_BASELINE_FONT_SCALE
        val consoleBaseline = baseline && (theme == AppTheme.HARDWARE || theme == AppTheme.FRONT_DEPTH)
        val stretchGraph = baseline && theme == AppTheme.OBSIDIAN
        return DashboardLayoutPlan(
            cardHeight = if (baseline && !consoleBaseline) 0 else ViewGroup.LayoutParams.WRAP_CONTENT,
            cardWeight = if (baseline && !consoleBaseline) 1f else 0f,
            liveHeight = if (baseline && !consoleBaseline) {
                (TALL_LIVE_HEIGHT_DP * density + 0.5f).toInt()
            } else {
                ViewGroup.LayoutParams.WRAP_CONTENT
            },
            graphHeight = if (stretchGraph) 0 else (COMPACT_GRAPH_HEIGHT_DP * density + 0.5f).toInt(),
            graphWeight = if (stretchGraph) 1f else 0f,
            actionHeight = if (consoleBaseline) 0 else ViewGroup.LayoutParams.WRAP_CONTENT,
            actionWeight = if (consoleBaseline) 1f else 0f,
            spaceWeight = if (baseline) 0f else 1f
        )
    }

    fun apply(root: View, theme: AppTheme = AppTheme.OBSIDIAN) {
        val content = root.findViewById<ViewGroup>(R.id.content) ?: return
        val cardStack = root.findViewById<View>(R.id.cardStack) ?: return
        val liveCard = root.findViewById<View>(R.id.liveCard) ?: return
        val graph = root.findViewById<View>(R.id.trafficGraph) ?: return
        val actionRow = root.findViewById<View>(R.id.actionRow)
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
        liveParams.weight = 0f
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
}
