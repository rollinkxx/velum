package com.rollinkxx.velum

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import java.text.NumberFormat
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

internal data class TrafficAxisScale(val max: Long, val step: Long)

internal fun trafficAxisScale(peak: Long): TrafficAxisScale {
    val safePeak = peak.coerceAtLeast(1L)
    val rawStep = safePeak / 3.0
    val exponent = floor(log10(rawStep)).toInt()
    val base = 10.0.pow(exponent)
    val fraction = rawStep / base
    val niceFraction = when {
        fraction <= 1.0 -> 1.0
        fraction <= 2.0 -> 2.0
        fraction <= 5.0 -> 5.0
        else -> 10.0
    }
    val step = (niceFraction * base).roundToLong().coerceAtLeast(1L)
    return TrafficAxisScale(max = step * 3L, step = step)
}

internal fun trafficAxisLabel(value: Long): String {
    if (value <= 0L) return "0"
    val divisor: Double
    val unit: String
    when {
        value >= 1_000_000L -> { divisor = 1_000_000.0; unit = "Mbps" }
        value >= 1_000L -> { divisor = 1_000.0; unit = "Kbps" }
        else -> { divisor = 1.0; unit = "bps" }
    }
    val amount = value / divisor
    val format = NumberFormat.getNumberInstance().apply {
        maximumFractionDigits = if (amount < 10.0) 1 else 0
        minimumFractionDigits = 0
    }
    return "${format.format(amount)} $unit"
}

internal data class TrafficWindowStats(
    val peakDownload: Long,
    val peakUpload: Long,
    val averageDownload: Long,
    val averageUpload: Long,
    val sampleCount: Int
)

/**
 * Grafik telemetri 3D bergaya prism. Hanya membaca sampel nyata dari WireGuard.
 * Statistik memakai jendela 60 detik; animasi berhenti saat tidak terlihat atau
 * reduced-motion aktif.
 */
class PrismTrafficView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class Sample(val download: Long, val upload: Long, val atMs: Long)

    private val samples = ArrayDeque<Sample>()
    private val density = resources.displayMetrics.density
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.prism_line)
        alpha = 150
        strokeWidth = 1f * density
        style = Paint.Style.STROKE
    }
    private val downLine = linePaint(ContextCompat.getColor(context, R.color.prism_ice))
    private val upLine = linePaint(ContextCompat.getColor(context, R.color.prism_gold))
    private val downFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val upFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.prism_muted)
        textSize = 9f * density
        textAlign = Paint.Align.CENTER
    }
    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.prism_muted)
        alpha = 210
        textSize = 8f * density
        textAlign = Paint.Align.RIGHT
    }

    private var active = false
    private var shimmer = 0f
    private var animator: ValueAnimator? = null

    init {
        isClickable = false
        isLongClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun addSample(
        downloadBytesPerSecond: Long,
        uploadBytesPerSecond: Long,
        nowMs: Long = SystemClock.elapsedRealtime()
    ) {
        samples.addLast(
            Sample(
                downloadBytesPerSecond.coerceAtLeast(0L),
                uploadBytesPerSecond.coerceAtLeast(0L),
                nowMs
            )
        )
        while (samples.size > MAX_SAMPLES || (samples.isNotEmpty() && nowMs - samples.first().atMs > WINDOW_MS)) {
            samples.removeFirst()
        }
        invalidate()
    }

    fun clearSamples() {
        samples.clear()
        invalidate()
    }

    internal fun stats(): TrafficWindowStats {
        if (samples.isEmpty()) return TrafficWindowStats(0L, 0L, 0L, 0L, 0)
        var peakDown = 0L
        var peakUp = 0L
        var sumDown = 0L
        var sumUp = 0L
        samples.forEach {
            peakDown = maxOf(peakDown, it.download)
            peakUp = maxOf(peakUp, it.upload)
            sumDown = saturatingAdd(sumDown, it.download)
            sumUp = saturatingAdd(sumUp, it.upload)
        }
        val count = samples.size
        return TrafficWindowStats(
            peakDownload = peakDown,
            peakUpload = peakUp,
            averageDownload = sumDown / count,
            averageUpload = sumUp / count,
            sampleCount = count
        )
    }

    private fun saturatingAdd(left: Long, right: Long): Long =
        if (Long.MAX_VALUE - left < right) Long.MAX_VALUE else left + right

    fun setActive(value: Boolean) {
        active = value
        syncAnimation()
        invalidate()
    }

    private fun syncAnimation() {
        val shouldAnimate = active && isShown && animationsAllowed()
        if (shouldAnimate && animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1800L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    shimmer = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else if (!shouldAnimate) {
            animator?.cancel()
            animator = null
            shimmer = 0f
        }
    }

    private fun animationsAllowed(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
            return false
        }
        return runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) > 0f
        }.getOrDefault(true)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncAnimation()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncAnimation()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        syncAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val hasSamples = samples.size >= 2
        val axisWidth = if (hasSamples) 44f * density else 0f
        val left = paddingLeft + 1f + axisWidth
        val right = width - paddingRight - 1f
        val top = paddingTop + 6f * density
        val bottom = height - paddingBottom - 4f * density
        if (right <= left || bottom <= top) return

        if (!hasSamples) {
            drawGrid(canvas, left, right, top, bottom)
            canvas.drawText(
                context.getString(R.string.ui_graph_empty),
                (left + right) / 2f,
                (top + bottom) / 2f,
                emptyPaint
            )
            return
        }

        val peak = samples.maxOfOrNull { maxOf(it.download, it.upload) }?.coerceAtLeast(1L) ?: 1L
        val axis = trafficAxisScale(peak)
        drawGrid(canvas, left, right, top, bottom)
        for (i in 0..3) {
            val y = bottom - (bottom - top) * i / 3f
            canvas.drawText(
                trafficAxisLabel(axis.step * i),
                left - 5f * density,
                y + axisPaint.textSize * 0.35f,
                axisPaint
            )
        }
        canvas.drawLine(left, top, left, bottom, gridPaint)
        drawSeries(canvas, true, left, right, top, bottom, axis.max)
        drawSeries(canvas, false, left, right, top, bottom, axis.max)

        // A moving light bead makes the live state feel alive without touching data.
        if (active) {
            val beadX = left + (right - left) * shimmer
            glowPaint.shader = LinearGradient(
                beadX - 18f * density, 0f, beadX + 18f * density, 0f,
                intArrayOf(Color.TRANSPARENT, Color.argb(120, 159, 216, 255), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(beadX - 18f * density, top, beadX + 18f * density, bottom, glowPaint)
            glowPaint.shader = null
        }
    }

    private fun drawGrid(canvas: Canvas, left: Float, right: Float, top: Float, bottom: Float) {
        for (i in 0..3) {
            val y = bottom - (bottom - top) * i / 3f
            canvas.drawLine(left, y, right, y, gridPaint)
        }
        for (i in 0..4) {
            val x = left + (right - left) * i / 4f
            canvas.drawLine(x, top, x, bottom, gridPaint)
        }
    }

    private fun drawSeries(
        canvas: Canvas,
        download: Boolean,
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
        peak: Long
    ) {
        val color = if (download) {
            ContextCompat.getColor(context, R.color.prism_ice)
        } else {
            ContextCompat.getColor(context, R.color.prism_gold)
        }
        val line = if (download) downLine else upLine
        val fill = if (download) downFill else upFill
        val span = right - left
        val chartHeight = bottom - top
        val path = Path()
        val area = Path()
        samples.forEachIndexed { index, sample ->
            val value = if (download) sample.download else sample.upload
            val x = left + span * index / (samples.size - 1).toFloat()
            val y = bottom - (value.toFloat() / peak).coerceIn(0f, 1f) * chartHeight
            if (index == 0) {
                path.moveTo(x, y)
                area.moveTo(x, bottom)
                area.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                area.lineTo(x, y)
            }
        }
        area.lineTo(right, bottom)
        area.close()
        fill.shader = LinearGradient(
            0f, top, 0f, bottom,
            withAlpha(color, 92),
            withAlpha(color, 2),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(area, fill)
        fill.shader = null
        canvas.drawPath(path, line)

        val last = samples.last()
        val lastValue = if (download) last.download else last.upload
        val lastX = right
        val lastY = bottom - (lastValue.toFloat() / peak).coerceIn(0f, 1f) * chartHeight
        dotPaint.color = withAlpha(color, 235)
        canvas.drawCircle(lastX, lastY, 3.2f * density, dotPaint)
    }

    private fun linePaint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeWidth = 2.2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private companion object {
        const val MAX_SAMPLES = 60
        const val WINDOW_MS = 60_000L
    }
}
