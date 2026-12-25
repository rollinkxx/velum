package com.rollinkxx.velum

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.roundToInt

/**
 * VU ladder tema Hardware Console 3D: deretan segmen LED yang menyala mengikuti
 * laju nyata dari WireGuard, dengan satu segmen puncak ditandai lebih terang.
 *
 * Skala logaritmik (1 KiB/s -> ~7% bar) dipakai agar lalu lintas kecil tetap
 * terlihat tanpa membuat laju besar langsung memenuhi bar.
 */
class LedLadderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var onColor = 0xFFFFB020.toInt()
    private var offColor = 0xFF343A40.toInt()
    private var peakColor = 0xFFFFE0A3.toInt()
    private var level = 0f
    private var peakLevel = 0f

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun applyPalette(palette: ThemePalette, down: Boolean): LedLadderView {
        onColor = if (down) palette.down else palette.up
        offColor = palette.line
        peakColor = palette.accentHi
        invalidate()
        return this
    }

    /** Laju dan puncak dalam byte/detik; keduanya dinormalisasi dengan skala log. */
    fun setRates(currentBytesPerSecond: Long, peakBytesPerSecond: Long) {
        level = levelFor(currentBytesPerSecond)
        peakLevel = levelFor(peakBytesPerSecond)
        invalidate()
    }

    fun clear() = setRates(0L, 0L)

    private fun levelFor(bytesPerSecond: Long): Float {
        if (bytesPerSecond <= 0L) return 0f
        val kib = bytesPerSecond / 1024.0
        // 4 dekade (1 KiB/s .. 10 MiB/s) memetakan ke 0..1.
        return (log10(1.0 + kib) / 4.0).toFloat().coerceIn(0f, 1f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val count = SEGMENTS
        val gap = GAP_DP * density
        val segmentWidth = (width - gap * (count - 1)) / count
        if (segmentWidth <= 0f || height <= 0) return
        val radius = 2f * density
        val lit = ceil(level * count).toInt().coerceIn(0, count)
        val peakIndex = (peakLevel * (count - 1)).roundToInt().coerceIn(0, count - 1)
        val showPeak = peakLevel > 0f
        for (index in 0 until count) {
            val left = index * (segmentWidth + gap)
            rect.set(left, 0f, left + segmentWidth, height.toFloat())
            val litHere = index < lit
            paint.color = when {
                litHere -> onColor
                showPeak && index == peakIndex -> dim(peakColor)
                else -> offColor
            }
            if (showPeak && index == peakIndex) {
                paint.color = if (litHere) peakColor else dim(peakColor)
            }
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }

    private fun dim(color: Int): Int {
        val r = (android.graphics.Color.red(color) * 0.45f).toInt()
        val g = (android.graphics.Color.green(color) * 0.45f).toInt()
        val b = (android.graphics.Color.blue(color) * 0.45f).toInt()
        return android.graphics.Color.rgb(r, g, b)
    }

    private companion object {
        const val SEGMENTS = 11
        const val GAP_DP = 3f
    }
}
