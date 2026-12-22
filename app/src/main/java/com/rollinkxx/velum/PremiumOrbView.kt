package com.rollinkxx.velum

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat

/**
 * Orb kaca 3D untuk status koneksi. Animasi hanya berjalan saat view terlihat;
 * reduced-motion (animator scale 0) mematikan loop sepenuhnya.
 */
class PremiumOrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val checkPath = Path()

    private var phase: ConnectionUiState = ConnectionUiState.IDLE
    private var tunnelUp = false
    private var pulse = 0f
    private var rotation = 0f
    private var animator: ValueAnimator? = null

    private val champagne = ContextCompat.getColor(context, R.color.prism_champagne)
    private var accentColor = ContextCompat.getColor(context, R.color.prism_gold)
    private var signalColor = ContextCompat.getColor(context, R.color.prism_jade)
    private var foregroundColor = ContextCompat.getColor(context, R.color.prism_ice)
    private var dangerColor = ContextCompat.getColor(context, R.color.prism_danger)
    private var metal = false

    /**
     * Menyesuaikan orb dengan tema aktif. Tema Hardware memakai gaya knob logam
     * bertingkat (bukan bola kaca) dengan penanda amber di kepala knob.
     */
    fun applyPalette(palette: ThemePalette) {
        metal = palette.isHardware
        accentColor = palette.accent
        signalColor = palette.signal
        foregroundColor = palette.down
        dangerColor = palette.danger
        invalidate()
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        isClickable = false
        isFocusable = false
        contentDescription = context.getString(R.string.ui_status_off)
    }

    fun setState(state: ConnectionUiState, up: Boolean) {
        phase = state
        tunnelUp = up
        syncAnimation()
        invalidate()
    }

    private fun syncAnimation() {
        val shouldAnimate = isShown && (tunnelUp || phase != ConnectionUiState.IDLE) && animationsAllowed()
        if (shouldAnimate && animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 2200L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    val value = it.animatedValue as Float
                    pulse = value
                    rotation = value * 360f
                    invalidate()
                }
                start()
            }
        } else if (!shouldAnimate) {
            animator?.cancel()
            animator = null
            pulse = 0f
            rotation = 0f
            invalidate()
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
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) * 0.29f
        if (radius <= 0f) return
        val accent = when {
            phase == ConnectionUiState.CONNECTING -> accentColor
            phase == ConnectionUiState.DISCONNECTING -> dangerColor
            tunnelUp -> signalColor
            else -> foregroundColor
        }
        val breathe = if (tunnelUp && phase == ConnectionUiState.IDLE) {
            0.5f + 0.5f * kotlin.math.sin(pulse * Math.PI.toFloat() * 2f)
        } else {
            0f
        }

        // Ambient depth glow.
        glowPaint.shader = RadialGradient(
            cx, cy, radius * 2.2f,
            intArrayOf(withAlpha(accent, (48 + 30 * breathe).toInt()), withAlpha(accent, 12), Color.TRANSPARENT),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius * 2.2f, glowPaint)
        glowPaint.shader = null

        // Cast shadow terpisah dari bodi: offset kanan-bawah, tepi melunak.
        val shadowX = 4f * density
        val shadowY = 6f * density
        bodyPaint.color = Color.argb(34, 0, 0, 0)
        canvas.drawOval(
            cx - radius * 1.05f + shadowX, cy + radius * 0.70f + shadowY,
            cx + radius * 1.05f + shadowX, cy + radius * 1.24f + shadowY,
            bodyPaint
        )
        bodyPaint.color = Color.argb(58, 0, 0, 0)
        canvas.drawOval(
            cx - radius * 0.82f + shadowX * 0.6f, cy + radius * 0.78f + shadowY * 0.6f,
            cx + radius * 0.82f + shadowX * 0.6f, cy + radius * 1.12f + shadowY * 0.6f,
            bodyPaint
        )

        // Dashed orbital ring.
        ringPaint.color = withAlpha(accent, 105)
        ringPaint.strokeWidth = 1.2f * density
        ringPaint.pathEffect = DashPathEffect(floatArrayOf(3f * density, 7f * density), rotation)
        canvas.drawCircle(cx, cy, radius * 1.48f, ringPaint)
        ringPaint.pathEffect = null
        dotPaint.color = withAlpha(accent, 230)
        val orbitAngle = Math.toRadians((rotation + 35f).toDouble())
        canvas.drawCircle(
            cx + (radius * 1.48f * kotlin.math.cos(orbitAngle)).toFloat(),
            cy + (radius * 1.48f * kotlin.math.sin(orbitAngle)).toFloat(),
            2.8f * density,
            dotPaint
        )

        if (metal) {
            drawKnob(canvas, cx, cy, radius, accent)
        } else {
            // Glass body: cool top-left highlight fading into near-black.
            bodyPaint.shader = LinearGradient(
                cx - radius, cy - radius, cx + radius, cy + radius,
                intArrayOf(Color.rgb(44, 58, 72), Color.rgb(12, 20, 29), Color.rgb(4, 8, 12)),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius, bodyPaint)
            bodyPaint.shader = null

            // Metallic outer bezel and inner bevel.
            ringPaint.color = withAlpha(accent, 235)
            ringPaint.strokeWidth = radius * 0.055f
            canvas.drawCircle(cx, cy, radius * 0.98f, ringPaint)
            ringPaint.color = withAlpha(champagne, 80)
            ringPaint.strokeWidth = radius * 0.018f
            canvas.drawCircle(cx, cy, radius * 0.82f, ringPaint)

            // Specular sweep.
            ringPaint.color = Color.argb(170, 255, 248, 225)
            ringPaint.strokeWidth = radius * 0.035f
            canvas.drawArc(
                cx - radius * 0.78f, cy - radius * 0.78f,
                cx + radius * 0.78f, cy + radius * 0.78f,
                205f, 62f, false, ringPaint
            )

            // Inner lens.
            bodyPaint.shader = RadialGradient(
                cx - radius * 0.12f, cy - radius * 0.18f, radius * 0.52f,
                intArrayOf(withAlpha(accent, 95), withAlpha(accent, 18), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius * 0.58f, bodyPaint)
            bodyPaint.shader = null
        }

        when {
            phase == ConnectionUiState.CONNECTING -> drawConnecting(canvas, cx, cy, radius, accent)
            tunnelUp -> drawConnected(canvas, cx, cy, radius)
            else -> drawDisconnected(canvas, cx, cy, radius, accent)
        }
    }

    /**
     * Knob logam bertingkat untuk tema Hardware Console 3D: cakram logam gelap,
     * cincin luar pekat, alur knurl di tepi, dan penanda amber di kepala knob.
     * Efek CSS (conic-gradient, bayangan ganda) disederhanakan agar tetap tajam
     * dan murah di Canvas.
     */
    private fun drawKnob(canvas: Canvas, cx: Float, cy: Float, radius: Float, accent: Int) {
        bodyPaint.shader = RadialGradient(
            cx - radius * 0.22f, cy - radius * 0.28f, radius * 1.25f,
            intArrayOf(Color.rgb(96, 105, 114), Color.rgb(58, 66, 74), Color.rgb(21, 26, 30)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, bodyPaint)
        bodyPaint.shader = null

        // Cincin luar pekat + bevel dalam.
        ringPaint.color = Color.rgb(10, 12, 14)
        ringPaint.strokeWidth = radius * 0.10f
        canvas.drawCircle(cx, cy, radius * 0.95f, ringPaint)
        ringPaint.color = Color.argb(70, 255, 255, 255)
        ringPaint.strokeWidth = radius * 0.02f
        canvas.drawCircle(cx, cy, radius * 0.84f, ringPaint)

        // Alur knurl di tepi knob.
        ringPaint.color = Color.argb(90, 12, 15, 18)
        ringPaint.strokeWidth = radius * 0.035f
        for (angle in 0 until 360 step 12) {
            val rad = Math.toRadians(angle.toDouble())
            val cos = kotlin.math.cos(rad).toFloat()
            val sin = kotlin.math.sin(rad).toFloat()
            canvas.drawLine(
                cx + cos * radius * 0.86f, cy + sin * radius * 0.86f,
                cx + cos * radius * 0.97f, cy + sin * radius * 0.97f,
                ringPaint
            )
        }

        // Penanda amber di kepala knob.
        dotPaint.color = withAlpha(accent, 235)
        canvas.drawRoundRect(
            cx - radius * 0.045f, cy - radius * 0.92f,
            cx + radius * 0.045f, cy - radius * 0.62f,
            radius * 0.05f, radius * 0.05f, dotPaint
        )
    }

    private fun drawConnected(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        dotPaint.shader = RadialGradient(
            cx, cy, radius * 0.42f,
            intArrayOf(Color.WHITE, withAlpha(signalColor, 235), withAlpha(signalColor, 20)),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius * 0.42f, dotPaint)
        dotPaint.shader = null
        iconPaint.color = Color.rgb(2, 18, 13)
        iconPaint.strokeWidth = radius * 0.115f
        checkPath.reset()
        checkPath.moveTo(cx - radius * 0.20f, cy + radius * 0.01f)
        checkPath.lineTo(cx - radius * 0.04f, cy + radius * 0.16f)
        checkPath.lineTo(cx + radius * 0.24f, cy - radius * 0.15f)
        canvas.drawPath(checkPath, iconPaint)
    }

    private fun drawConnecting(canvas: Canvas, cx: Float, cy: Float, radius: Float, accent: Int) {
        ringPaint.color = withAlpha(accent, 70)
        ringPaint.strokeWidth = radius * 0.14f
        canvas.drawArc(
            cx - radius * 0.52f, cy - radius * 0.52f,
            cx + radius * 0.52f, cy + radius * 0.52f,
            rotation - 60f, 115f, false, ringPaint
        )
        ringPaint.color = accent
        ringPaint.strokeWidth = radius * 0.085f
        canvas.drawArc(
            cx - radius * 0.52f, cy - radius * 0.52f,
            cx + radius * 0.52f, cy + radius * 0.52f,
            rotation - 60f, 115f, false, ringPaint
        )
        dotPaint.color = withAlpha(accent, 210)
        canvas.drawCircle(cx, cy, radius * 0.09f, dotPaint)
    }

    private fun drawDisconnected(canvas: Canvas, cx: Float, cy: Float, radius: Float, accent: Int) {
        dotPaint.color = withAlpha(accent, 35)
        canvas.drawCircle(cx, cy, radius * 0.32f, dotPaint)
        iconPaint.color = withAlpha(accent, 220)
        iconPaint.strokeWidth = radius * 0.07f
        val inset = radius * 0.20f
        canvas.drawLine(cx - inset, cy - inset, cx + inset, cy + inset, iconPaint)
        canvas.drawLine(cx + inset, cy - inset, cx - inset, cy + inset, iconPaint)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
