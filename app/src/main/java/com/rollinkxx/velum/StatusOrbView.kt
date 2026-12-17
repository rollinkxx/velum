package com.rollinkxx.velum

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat

/**
 * Orb status 3D untuk dashboard. Menggambar glow, bezel metalik, kaca gelap,
 * dan simbol state. Animasi hanya aktif pada state CONNECTING.
 */
class StatusOrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val checkPath = Path()
    private var centerX = 0f
    private var centerY = 0f
    private var radius = 0f
    private var state = ConnectionUiState.IDLE
    private var tunnelUp = false
    private var rotation = 0f
    private var animator: ValueAnimator? = null
    private var bodyShader: RadialGradient? = null
    private var connectedShader: RadialGradient? = null
    private var glowOffShader: RadialGradient? = null
    private var glowGoldShader: RadialGradient? = null
    private var glowGreenShader: RadialGradient? = null

    private val gold = ContextCompat.getColor(context, R.color.gold)
    private val goldBright = ContextCompat.getColor(context, R.color.gold_bright)
    private val green = ContextCompat.getColor(context, R.color.ok)
    private val silver = ContextCompat.getColor(context, R.color.fg)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setState(phase: ConnectionUiState, up: Boolean) {
        if (state == phase && tunnelUp == up) return
        state = phase
        tunnelUp = up
        syncAnimation()
        invalidate()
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

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        centerX = w / 2f
        centerY = h / 2f
        radius = minOf(w, h) * 0.41f
        checkPath.reset()
        checkPath.moveTo(centerX - radius * 0.43f, centerY + radius * 0.02f)
        checkPath.lineTo(centerX - radius * 0.08f, centerY + radius * 0.36f)
        checkPath.lineTo(centerX + radius * 0.48f, centerY - radius * 0.34f)
        bodyShader = RadialGradient(
            centerX - radius * 0.25f, centerY - radius * 0.35f, radius * 1.45f,
            intArrayOf(Color.rgb(62, 66, 72), Color.rgb(22, 24, 27), Color.rgb(5, 5, 6)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        connectedShader = RadialGradient(
            centerX, centerY, radius * 0.78f,
            intArrayOf(Color.rgb(57, 255, 169), Color.rgb(0, 126, 78)),
            null,
            Shader.TileMode.CLAMP
        )
        glowOffShader = glowShader(silver)
        glowGoldShader = glowShader(goldBright)
        glowGreenShader = glowShader(green)
        invalidate()
    }

    private fun syncAnimation() {
        val shouldAnimate = !tunnelUp && state == ConnectionUiState.CONNECTING
        if (shouldAnimate && animator == null) {
            animator = ValueAnimator.ofFloat(0f, 360f).apply {
                duration = 1400L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    rotation = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else if (!shouldAnimate) {
            animator?.cancel()
            animator = null
            rotation = 0f
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (radius <= 0f) return

        // Soft ambient glow.
        glowPaint.shader = when {
            tunnelUp -> glowGreenShader
            state == ConnectionUiState.CONNECTING -> glowGoldShader
            else -> glowOffShader
        }
        canvas.drawCircle(centerX, centerY, radius * 1.65f, glowPaint)
        glowPaint.shader = null

        // Dark glass body with a cool metallic rim.
        bodyPaint.shader = bodyShader
        canvas.drawCircle(centerX, centerY, radius, bodyPaint)
        bodyPaint.shader = null

        // Outer metal bezel.
        ringPaint.color = withAlpha(if (tunnelUp) green else gold, 235)
        ringPaint.strokeWidth = radius * 0.055f
        canvas.drawCircle(centerX, centerY, radius * 0.98f, ringPaint)

        // Inner silver/gold contour and top specular reflection.
        ringPaint.color = withAlpha(goldBright, 100)
        ringPaint.strokeWidth = radius * 0.018f
        canvas.drawCircle(centerX, centerY, radius * 0.80f, ringPaint)
        ringPaint.color = withAlpha(Color.WHITE, 70)
        ringPaint.strokeWidth = radius * 0.025f
        canvas.drawArc(
            centerX - radius * 0.68f,
            centerY - radius * 0.68f,
            centerX + radius * 0.68f,
            centerY + radius * 0.68f,
            205f, 70f, false, ringPaint
        )

        when {
            tunnelUp -> drawConnected(canvas)
            state == ConnectionUiState.CONNECTING -> drawConnecting(canvas)
            else -> drawDisconnected(canvas)
        }
    }

    private fun drawDisconnected(canvas: Canvas) {
        iconPaint.color = withAlpha(silver, 235)
        iconPaint.strokeWidth = radius * 0.11f
        val inset = radius * 0.48f
        canvas.drawLine(centerX - inset, centerY - inset, centerX + inset, centerY + inset, iconPaint)
        ringPaint.color = withAlpha(silver, 110)
        ringPaint.strokeWidth = radius * 0.035f
        canvas.drawCircle(centerX, centerY, radius * 0.64f, ringPaint)
    }

    private fun drawConnecting(canvas: Canvas) {
        // Dark glass center with a dim metallic ring and one short rotating arc.
        ringPaint.color = withAlpha(gold, 145)
        ringPaint.strokeWidth = radius * 0.105f
        canvas.drawCircle(centerX, centerY, radius * 0.65f, ringPaint)
        // Wide translucent halo keeps the moving arc readable without turning the
        // whole ring into a continuous neon outline.
        ringPaint.color = withAlpha(goldBright, 70)
        ringPaint.strokeWidth = radius * 0.17f
        canvas.drawArc(
            centerX - radius * 0.65f,
            centerY - radius * 0.65f,
            centerX + radius * 0.65f,
            centerY + radius * 0.65f,
            rotation - 70f, 105f, false, ringPaint
        )
        ringPaint.color = goldBright
        ringPaint.strokeWidth = radius * 0.095f
        canvas.drawArc(
            centerX - radius * 0.65f,
            centerY - radius * 0.65f,
            centerX + radius * 0.65f,
            centerY + radius * 0.65f,
            rotation - 70f, 105f, false, ringPaint
        )
    }

    private fun drawConnected(canvas: Canvas) {
        glowPaint.shader = connectedShader
        canvas.drawCircle(centerX, centerY, radius * 0.68f, glowPaint)
        glowPaint.shader = null
        iconPaint.color = Color.WHITE
        iconPaint.strokeWidth = radius * 0.13f
        canvas.drawPath(checkPath, iconPaint)
    }

    private fun glowShader(color: Int): RadialGradient = RadialGradient(
        centerX, centerY, radius * 1.65f,
        intArrayOf(withAlpha(color, 105), withAlpha(color, 24), Color.TRANSPARENT),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
