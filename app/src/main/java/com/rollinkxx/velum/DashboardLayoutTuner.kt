package com.rollinkxx.velum

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Space

/**
 * Memilih distribusi tinggi dashboard sesuai docs/layout-contract.md.
 *
 * Mode baseline (layar >=700dp, font <=1.15) mengikuti struktur v1.0.32:
 * cardStack 0dp + weight=1, liveCard 288dp, grafik 0dp + weight=1.
 * Di luar itu dipakai mode kompak: kartu wrap_content, grafik 60dp, dan
 * ScrollView yang menggulir agar teks besar tidak terpotong.
 */
internal object DashboardLayoutTuner {

    // 780dp memberi margin agar konten baseline (fixed top ~390dp + kartu 376dp)
    // tidak terpotong pada layar 700-779dp; rentang itu memakai mode kompak.
    private const val TALL_SCREEN_DP = 780
    private const val MAX_BASELINE_FONT_SCALE = 1.15f
    private const val TALL_LIVE_HEIGHT_DP = 288
    private const val COMPACT_GRAPH_HEIGHT_DP = 60

    fun apply(root: View) {
        val content = root.findViewById<ViewGroup>(R.id.content) ?: return
        val cardStack = root.findViewById<View>(R.id.cardStack) ?: return
        val liveCard = root.findViewById<View>(R.id.liveCard) ?: return
        val graph = root.findViewById<View>(R.id.trafficGraph) ?: return

        val config = root.resources.configuration
        val density = root.resources.displayMetrics.density
        val baseline = config.screenHeightDp >= TALL_SCREEN_DP &&
            config.fontScale <= MAX_BASELINE_FONT_SCALE

        val cardParams = cardStack.layoutParams as LinearLayout.LayoutParams
        cardParams.height = if (baseline) 0 else ViewGroup.LayoutParams.WRAP_CONTENT
        cardParams.weight = if (baseline) 1f else 0f
        cardStack.layoutParams = cardParams

        val liveParams = liveCard.layoutParams as LinearLayout.LayoutParams
        liveParams.height = if (baseline) {
            (TALL_LIVE_HEIGHT_DP * density + 0.5f).toInt()
        } else {
            ViewGroup.LayoutParams.WRAP_CONTENT
        }
        liveCard.layoutParams = liveParams

        val graphParams = graph.layoutParams as LinearLayout.LayoutParams
        graphParams.height = if (baseline) 0 else (COMPACT_GRAPH_HEIGHT_DP * density + 0.5f).toInt()
        graphParams.weight = if (baseline) 1f else 0f
        graph.layoutParams = graphParams

        for (index in 0 until content.childCount) {
            val child = content.getChildAt(index)
            if (child is Space) {
                val params = child.layoutParams as? LinearLayout.LayoutParams ?: continue
                if (params.height == 0) {
                    params.weight = if (baseline) 0f else 1f
                    child.layoutParams = params
                }
            }
        }
    }
}
