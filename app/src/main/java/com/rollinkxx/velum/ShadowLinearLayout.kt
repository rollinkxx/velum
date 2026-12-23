package com.rollinkxx.velum

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.util.LruCache
import android.widget.LinearLayout
import kotlin.math.ceil

/**
 * LinearLayout yang menggambar bayangan lembut untuk view target sebelum anak-anaknya.
 * Bitmap blur dirender di canvas software lalu ditempel, sehingga offset besar tetap
 * presisi di perangkat yang memakai hardware rendering.
 */
class ShadowLinearLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private var palette: ThemePalette? = null
    private var targets: List<Pair<Int, ShadowKind>> = emptyList()
    private val bitmaps = LruCache<String, Bitmap>(8)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = Rect()

    init {
        clipChildren = false
        clipToPadding = false
    }

    fun bindShadows(palette: ThemePalette, targets: List<Pair<Int, ShadowKind>>) {
        this.palette = palette
        this.targets = targets
        for ((id, _) in targets) findViewById<android.view.View>(id)?.elevation = 0f
        bitmaps.evictAll()
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val current = palette
        if (current != null) {
            val density = resources.displayMetrics.density
            for ((id, kind) in targets) {
                val view = findViewById<android.view.View>(id) ?: continue
                if (view.visibility != VISIBLE || view.width <= 0 || view.height <= 0) continue
                locate(view, rect)
                if (kind == ShadowKind.ORB) {
                    val inset = (minOf(rect.width(), rect.height()) * 0.21f).toInt()
                    rect.inset(inset, inset)
                }
                drawShadow(canvas, rect, kind, current, density)
            }
        }
        super.dispatchDraw(canvas)
    }

    private fun locate(view: android.view.View, out: Rect) {
        var x = 0
        var y = 0
        var cursor: android.view.View = view
        while (cursor !== this) {
            x += cursor.left
            y += cursor.top
            val parent = cursor.parent
            if (parent !is android.view.View) {
                out.setEmpty()
                return
            }
            cursor = parent
        }
        out.set(x, y, x + view.width, y + view.height)
    }

    private fun drawShadow(
        canvas: Canvas,
        target: Rect,
        kind: ShadowKind,
        palette: ThemePalette,
        density: Float
    ) {
        val spec = SoftShadow.spec(palette.theme, kind).scale(density)
        val box = SoftShadow.box(
            target.left.toFloat(), target.top.toFloat(),
            target.right.toFloat(), target.bottom.toFloat(), spec
        )
        val corner = when (kind) {
            ShadowKind.CARD -> 16f
            ShadowKind.BUTTON, ShadowKind.POWER -> 12f
            ShadowKind.CHIP, ShadowKind.THEME_CHIP -> 5f
            ShadowKind.ORB -> 0f
        } * density
        val pad = spec.blur + 2f * density
        val width = ceil(box.faceRight - box.faceLeft + pad * 2f).toInt()
        val height = ceil(box.faceBottom - box.faceTop + pad * 2f).toInt()
        if (width <= 0 || height <= 0) return
        val oval = kind == ShadowKind.ORB
        val key = "${width}x${height}:${spec.blur}:${spec.alpha}:${palette.shadow}:$corner:$oval"
        val shadow = bitmaps.get(key) ?: makeShadow(
            width, height, pad, corner, spec, palette.shadow, oval
        ).also { bitmaps.put(key, it) }
        canvas.drawBitmap(shadow, box.shadowLeft - pad, box.shadowTop - pad, null)
    }

    private fun makeShadow(
        width: Int,
        height: Int,
        pad: Float,
        corner: Float,
        spec: ScaledShadowSpec,
        color: Int,
        oval: Boolean
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        paint.reset()
        paint.isAntiAlias = true
        // BlurMaskFilter tidak selalu tersedia di canvas software/Robolectric; tumpuk
        // cincin translusen untuk falloff yang sama di perangkat dan screenshot.
        val steps = 20
        val ringAlpha = ((1.0 - Math.pow(1.0 - spec.alpha / 255.0, 1.0 / steps)) * 255.0).toInt()
        repeat(steps) { index ->
            val grow = spec.blur * (index + 1) / steps
            paint.color = Color.argb(
                ringAlpha.coerceAtLeast(1),
                Color.red(color),
                Color.green(color),
                Color.blue(color)
            )
            val face = RectF(
                pad - grow,
                pad - grow,
                width - pad + grow,
                height - pad + grow
            )
            if (oval) {
                canvas.drawOval(face, paint)
            } else {
                canvas.drawRoundRect(face, corner + grow, corner + grow, paint)
            }
        }
        return bitmap
    }
}
