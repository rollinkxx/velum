package com.rollinkxx.velum

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat

/** Grafik garis ringan tanpa library chart atau alokasi data besar. */
class TrafficGraphView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val download = ArrayDeque<Float>()
    private val upload = ArrayDeque<Float>()
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.card_stroke)
        strokeWidth = context.resources.displayMetrics.density
        style = Paint.Style.STROKE
    }
    private val downloadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.download)
        strokeWidth = 2.5f * context.resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
    }
    private val uploadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.upload)
        strokeWidth = 2.5f * context.resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
    }

    fun clearSamples() {
        download.clear()
        upload.clear()
        invalidate()
    }

    fun addSample(downloadBytesPerSecond: Float, uploadBytesPerSecond: Float) {
        download.addLast(downloadBytesPerSecond.coerceAtLeast(0f))
        upload.addLast(uploadBytesPerSecond.coerceAtLeast(0f))
        while (download.size > MAX_SAMPLES) download.removeFirst()
        while (upload.size > MAX_SAMPLES) upload.removeFirst()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val left = paddingLeft.toFloat()
        val right = (width - paddingRight).toFloat()
        val top = paddingTop.toFloat()
        val bottom = (height - paddingBottom).toFloat()
        val graphHeight = bottom - top
        if (right <= left || graphHeight <= 0f) return

        for (line in 0..3) {
            val y = top + graphHeight * line / 3f
            canvas.drawLine(left, y, right, y, gridPaint)
        }
        drawSeries(canvas, download, left, right, top, bottom, downloadPaint)
        drawSeries(canvas, upload, left, right, top, bottom, uploadPaint)
    }

    private fun drawSeries(
        canvas: Canvas,
        values: ArrayDeque<Float>,
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
        paint: Paint
    ) {
        if (values.size < 2) return
        val maxValue = maxOf(1f, download.maxOrNull() ?: 0f, upload.maxOrNull() ?: 0f)
        val path = Path()
        val span = (right - left).coerceAtLeast(1f)
        val height = (bottom - top).coerceAtLeast(1f)
        values.forEachIndexed { index, value ->
            val x = left + span * index / (values.size - 1).toFloat()
            val y = bottom - (value / maxValue).coerceIn(0f, 1f) * height
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, paint)
    }

    private companion object {
        const val MAX_SAMPLES = 36
    }
}
