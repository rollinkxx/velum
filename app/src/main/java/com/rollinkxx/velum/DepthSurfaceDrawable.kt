package com.rollinkxx.velum

import android.content.Context
import android.content.res.Resources
import android.content.res.TypedArray
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import androidx.core.graphics.ColorUtils
import org.xmlpull.v1.XmlPullParser

/**
 * Permukaan bertema dengan tiga lapis bayangan: rim light tipis di atas/kiri,
 * sisi objek yang diturunkan dari warna muka, dan cast shadow dari elevation
 * RenderNode (layer terpisah di belakang view). Tidak ada slab netral: sisi
 * selalu memakai warna muka yang digelapkan.
 */
class DepthSurfaceDrawable() : android.graphics.drawable.Drawable() {

    private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sidePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private var faceTop: Int = Color.TRANSPARENT
    private var faceBottom: Int = Color.TRANSPARENT
    private var sideColor: Int = Color.TRANSPARENT
    private var rimColor: Int = Color.TRANSPARENT
    private var borderColor: Int = Color.TRANSPARENT
    private var depthRight: Int = 0
    private var depthBottom: Int = 0
    private var cornerRadius: Float = 0f
    private var rimWidth: Float = 0f
    private var borderWidth: Float = 0f
    private var pressedDarken: Float = 0.12f

    private val face = RectF()
    private val side = RectF()
    private var pressed = false
    private var gradient: Shader? = null

    constructor(context: Context, attrs: AttributeSet? = null) : this() {
        if (attrs != null) {
            val a = context.obtainStyledAttributes(attrs, R.styleable.DepthSurfaceDrawable)
            try {
                parse(a)
            } finally {
                a.recycle()
            }
        }
    }

    override fun inflate(
        r: Resources,
        parser: XmlPullParser,
        attrs: AttributeSet,
        theme: Resources.Theme?
    ) {
        super.inflate(r, parser, attrs, theme)
        val a = r.obtainAttributes(attrs, R.styleable.DepthSurfaceDrawable)
        try {
            parse(a)
        } finally {
            a.recycle()
        }
    }

    private fun parse(a: TypedArray) {
        faceTop = a.getColor(R.styleable.DepthSurfaceDrawable_depthFace, Color.TRANSPARENT)
        faceBottom = a.getColor(R.styleable.DepthSurfaceDrawable_depthFaceBottom, faceTop)
        sideColor = a.getColor(R.styleable.DepthSurfaceDrawable_depthSide, faceBottom)
        rimColor = a.getColor(R.styleable.DepthSurfaceDrawable_depthRim, Color.TRANSPARENT)
        borderColor = a.getColor(R.styleable.DepthSurfaceDrawable_depthBorder, Color.TRANSPARENT)
        depthRight = a.getDimensionPixelSize(R.styleable.DepthSurfaceDrawable_depthRight, 0)
        depthBottom = a.getDimensionPixelSize(R.styleable.DepthSurfaceDrawable_depthBottom, 0)
        cornerRadius = a.getDimension(R.styleable.DepthSurfaceDrawable_depthCorner, 0f)
        rimWidth = a.getDimension(R.styleable.DepthSurfaceDrawable_depthRimWidth, 0f)
        borderWidth = a.getDimension(R.styleable.DepthSurfaceDrawable_depthBorderWidth, 0f)
        pressedDarken = a.getFloat(R.styleable.DepthSurfaceDrawable_depthPressedDarken, 0.12f)
        rimPaint.strokeWidth = rimWidth
        borderPaint.strokeWidth = borderWidth
        gradient = null
        invalidateSelf()
    }

    override fun isStateful(): Boolean = pressedDarken > 0f

    override fun onStateChange(state: IntArray): Boolean {
        val next = state.contains(android.R.attr.state_pressed)
        if (next == pressed) return false
        pressed = next
        gradient = null
        invalidateSelf()
        return true
    }

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        side.set(bounds)
        face.set(
            bounds.left.toFloat(),
            bounds.top.toFloat(),
            (bounds.right - depthRight).toFloat(),
            (bounds.bottom - depthBottom).toFloat()
        )
        gradient = null
    }

    override fun draw(canvas: Canvas) {
        if (face.width() <= 0f || face.height() <= 0f) return
        val radius = cornerRadius.coerceAtMost(minOf(face.width(), face.height()) / 2f)

        sidePaint.color = shade(sideColor, if (pressed) pressedDarken else 0f)
        canvas.drawRoundRect(side, radius, radius, sidePaint)

        val top = shade(faceTop, if (pressed) pressedDarken else 0f)
        val bottom = shade(faceBottom, if (pressed) pressedDarken else 0f)
        facePaint.shader = if (top == bottom) {
            null
        } else {
            gradient ?: LinearGradient(
                face.left, face.top, face.left, face.bottom,
                top, bottom, Shader.TileMode.CLAMP
            ).also { gradient = it }
        }
        facePaint.color = if (top == bottom) top else Color.WHITE
        canvas.drawRoundRect(face, radius, radius, facePaint)
        facePaint.shader = null

        if (borderWidth > 0f && Color.alpha(borderColor) > 0) {
            borderPaint.color = borderColor
            val inset = borderWidth / 2f
            canvas.drawRoundRect(
                face.left + inset, face.top + inset,
                face.right - inset, face.bottom - inset,
                (radius - inset).coerceAtLeast(0f),
                (radius - inset).coerceAtLeast(0f),
                borderPaint
            )
        }

        if (rimWidth > 0f && Color.alpha(rimColor) > 0) {
            val inset = rimWidth / 2f
            val start = radius.coerceAtLeast(rimWidth)
            rimPaint.color = rimColor
            canvas.drawLine(face.left + start, face.top + inset, face.right - start, face.top + inset, rimPaint)
            canvas.drawLine(face.left + inset, face.top + start, face.left + inset, face.bottom - start, rimPaint)
        }
    }

    override fun getOutline(outline: Outline) {
        val radius = cornerRadius.coerceAtMost(minOf(bounds.width(), bounds.height()) / 2f)
        outline.setRoundRect(bounds, radius)
    }

    override fun setAlpha(alpha: Int) {
        facePaint.alpha = alpha
        sidePaint.alpha = alpha
        rimPaint.alpha = alpha
        borderPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        facePaint.colorFilter = colorFilter
        sidePaint.colorFilter = colorFilter
        rimPaint.colorFilter = colorFilter
        borderPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Drawable")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT

    private fun shade(color: Int, amount: Float): Int {
        if (amount <= 0f) return color
        return ColorUtils.blendARGB(color, Color.BLACK, amount.coerceIn(0f, 1f))
    }
}
