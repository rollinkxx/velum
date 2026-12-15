package com.rollinkxx.velum

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/**
 * Grafik lalu lintas VPN yang hanya membaca sampel byte/detik dari WireGuard.
 *
 * Sumbu Y memakai satuan byte adaptif (B/s, KB/s, MB/s, GB/s). Download dan
 * upload berbagi skala yang sama agar perbandingannya tetap jujur. Grafik tidak
 * menerima input sentuh dan hanya menampilkan jendela sampel terbaru.
 */
class TrafficGraphView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class Sample(val download: Long, val upload: Long)

    private val samples = ArrayDeque<Sample>()
    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.scaledDensity
    private val labelWidth = 60f * density

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.card_stroke)
        alpha = 150
        strokeWidth = density
        style = Paint.Style.STROKE
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.muted)
        textSize = 10f * scaledDensity
        textAlign = Paint.Align.RIGHT
    }
    private val downloadColor = ContextCompat.getColor(context, R.color.download)
    private val uploadColor = ContextCompat.getColor(context, R.color.upload)
    private val downloadLine = linePaint(downloadColor)
    private val uploadLine = linePaint(uploadColor)
    private val downloadFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val uploadFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    init {
        isClickable = false
        isLongClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun clearSamples() {
        samples.clear()
        invalidate()
    }

    /** Menerima angka byte/detik apa adanya; tidak dikalikan delapan. */
    fun addSample(downloadBytesPerSecond: Long, uploadBytesPerSecond: Long) {
        samples.addLast(
            Sample(
                downloadBytesPerSecond.coerceAtLeast(0L),
                uploadBytesPerSecond.coerceAtLeast(0L)
            )
        )
        while (samples.size > MAX_SAMPLES) samples.removeFirst()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val left = paddingLeft + labelWidth
        val right = (width - paddingRight).toFloat()
        val top = paddingTop + 8f * density
        val bottom = (height - paddingBottom).toFloat() - 12f * density
        if (right <= left || bottom <= top) return

        val peak = samples.maxOfOrNull { maxOf(it.download, it.upload) } ?: 0L
        val scale = calculateScale(peak)
        val chartWidth = right - left
        val chartHeight = bottom - top

        // Kisi horizontal dan vertikal dibuat tipis agar data tetap menjadi fokus.
        for (tick in 0..3) {
            val fraction = tick / 3f
            val y = bottom - chartHeight * fraction
            canvas.drawLine(left, y, right, y, gridPaint)
            labelPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(
                formatAxis(scale.step * tick, scale.unitPower),
                left - 7f * density,
                y + labelPaint.textSize * 0.35f,
                labelPaint
            )
        }
        for (tick in 0..4) {
            val x = left + chartWidth * tick / 4f
            canvas.drawLine(x, top, x, bottom, gridPaint)
        }

        drawSeries(canvas, true, left, right, top, bottom, scale.maxBytes, downloadLine, downloadFill, downloadColor)
        drawSeries(canvas, false, left, right, top, bottom, scale.maxBytes, uploadLine, uploadFill, uploadColor)
    }

    private fun drawSeries(
        canvas: Canvas,
        downloadSeries: Boolean,
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
        maxBytes: Double,
        linePaint: Paint,
        fillPaint: Paint,
        color: Int
    ) {
        if (samples.size < 2) return
        val span = (right - left).coerceAtLeast(1f)
        val chartHeight = (bottom - top).coerceAtLeast(1f)
        val line = Path()
        val area = Path()

        samples.forEachIndexed { index, sample ->
            val rate = if (downloadSeries) sample.download else sample.upload
            val x = left + span * index / (samples.size - 1).toFloat()
            val y = bottom - ((rate.toDouble() / maxBytes).toFloat().coerceIn(0f, 1f) * chartHeight)
            if (index == 0) {
                line.moveTo(x, y)
                area.moveTo(x, bottom)
                area.lineTo(x, y)
            } else {
                line.lineTo(x, y)
                area.lineTo(x, y)
            }
        }
        area.lineTo(right, bottom)
        area.close()

        fillPaint.shader = LinearGradient(
            0f, top, 0f, bottom,
            withAlpha(color, 78),
            withAlpha(color, 3),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(area, fillPaint)
        fillPaint.shader = null
        canvas.drawPath(line, linePaint)

        // Titik sampel kecil memperjelas perubahan laju tanpa menjadikan grafik interaktif.
        samples.forEachIndexed { index, sample ->
            val rate = if (downloadSeries) sample.download else sample.upload
            val x = left + span * index / (samples.size - 1).toFloat()
            val y = bottom - ((rate.toDouble() / maxBytes).toFloat().coerceIn(0f, 1f) * chartHeight)
            pointPaint.color = color
            canvas.drawCircle(x, y, 2f * density, pointPaint)
        }
    }

    private data class AxisScale(
        val unitPower: Int,
        val step: Double,
        val maxBytes: Double
    )

    private fun calculateScale(peakBytes: Long): AxisScale {
        val safePeak = peakBytes.coerceAtLeast(1L).toDouble()
        var unitPower = when {
            safePeak >= GIB -> 3
            safePeak >= MIB -> 2
            safePeak >= KIB -> 1
            else -> 0
        }
        var step: Double
        var maxBytes: Double
        while (true) {
            val multiplier = 1024.0.pow(unitPower)
            val peakInUnit = safePeak / multiplier
            val rawStep = (peakInUnit / 3.0).coerceAtLeast(0.0001)
            val magnitude = 10.0.pow(floor(log10(rawStep)))
            val normalized = rawStep / magnitude
            val niceStep = when {
                normalized <= 1.0 -> 1.0
                normalized <= 2.0 -> 2.0
                normalized <= 2.5 -> 2.5
                normalized <= 5.0 -> 5.0
                else -> 10.0
            } * magnitude
            step = if (unitPower == 0) niceStep.coerceAtLeast(1.0) else niceStep.coerceAtLeast(1.0 / 1024.0)
            maxBytes = step * 3.0 * multiplier
            // Jika pembulatan sumbu melewati batas 1024, naikkan unit agar
            // label tetap ringkas dan tidak menampilkan angka seperti 1.500 KB/s.
            if (maxBytes >= multiplier * 1024.0 && unitPower < 3) {
                unitPower++
            } else {
                break
            }
        }
        return AxisScale(unitPower, step, maxBytes)
    }

    private fun formatAxis(value: Double, unitPower: Int): String {
        val number = if (unitPower == 0 || value >= 10.0) {
            String.format(Locale.US, "%.0f", value)
        } else {
            String.format(Locale.US, "%.1f", value).trimEnd('0').trimEnd('.')
        }.replace('.', ',')
        val unit = UNITS[unitPower]
        return "$number $unit/s"
    }

    private fun linePaint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeWidth = 2.5f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    private companion object {
        const val MAX_SAMPLES = 36
        const val KIB = 1024.0
        const val MIB = KIB * 1024.0
        const val GIB = MIB * 1024.0
        val UNITS = arrayOf("B", "KB", "MB", "GB")
    }
}

/** Grafik mini tanpa label untuk kartu kecepatan Download dan Upload. */
class TrafficSparklineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val values = ArrayDeque<Long>()
    private val density = resources.displayMetrics.density
    private var color = ContextCompat.getColor(context, R.color.download)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeWidth = 2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setSeriesColor(newColor: Int) {
        color = newColor
        line.color = newColor
        invalidate()
    }

    fun clearSamples() {
        values.clear()
        invalidate()
    }

    fun addSample(bytesPerSecond: Long) {
        values.addLast(bytesPerSecond.coerceAtLeast(0L))
        while (values.size > 12) values.removeFirst()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.size < 2 || width <= paddingLeft + paddingRight || height <= paddingTop + paddingBottom) return
        val left = paddingLeft.toFloat()
        val right = (width - paddingRight).toFloat()
        val top = paddingTop + 5f * density
        val bottom = height - paddingBottom - 3f * density
        val peak = values.maxOrNull()?.coerceAtLeast(1L)?.toDouble() ?: 1.0
        val span = right - left
        val chartHeight = bottom - top
        val path = Path()
        val area = Path()
        values.forEachIndexed { index, value ->
            val x = left + span * index / (values.size - 1).toFloat()
            val y = bottom - (value / peak).toFloat().coerceIn(0f, 1f) * chartHeight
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
            Color.argb(76, Color.red(color), Color.green(color), Color.blue(color)),
            Color.argb(2, Color.red(color), Color.green(color), Color.blue(color)),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(area, fill)
        fill.shader = null
        canvas.drawPath(path, line)
    }
}
