package com.rollinkxx.velum

import kotlin.math.roundToInt

/** Kelas objek yang memakai bayangan lembut kanan-bawah. */
enum class ShadowKind { CARD, BUTTON, POWER, CHIP, THEME_CHIP, ORB }

/**
 * Spesifikasi bayangan dalam dp. Sisi keras tetap digambar oleh drawable muka;
 * nilai di sini hanya mengatur bayangan lembut di belakangnya.
 */
data class ShadowSpec(
    val sideRight: Float,
    val sideBottom: Float,
    val dx: Float,
    val dy: Float,
    val blur: Float,
    val alphaPercent: Int
) {
    fun scale(density: Float): ScaledShadowSpec = ScaledShadowSpec(
        sideRight = sideRight * density,
        sideBottom = sideBottom * density,
        dx = dx * density,
        dy = dy * density,
        blur = blur * density,
        alpha = (alphaPercent * 255 / 100f).roundToInt()
    )
}

data class ScaledShadowSpec(
    val sideRight: Float,
    val sideBottom: Float,
    val dx: Float,
    val dy: Float,
    val blur: Float,
    val alpha: Int
)

/** Geometri muka dan bayangan relatif terhadap kotak view. */
data class ShadowBox(
    val faceLeft: Float,
    val faceTop: Float,
    val faceRight: Float,
    val faceBottom: Float,
    val shadowLeft: Float,
    val shadowTop: Float,
    val shadowRight: Float,
    val shadowBottom: Float
)

object SoftShadow {
    fun spec(theme: AppTheme, kind: ShadowKind): ShadowSpec {
        val base = when (kind) {
            ShadowKind.CARD -> ShadowSpec(13f, 13f, 24f, 25f, 18f, 40)
            ShadowKind.BUTTON -> ShadowSpec(7f, 13f, 15f, 23f, 16f, 40)
            ShadowKind.POWER -> ShadowSpec(9f, powerSideBottom(theme), 15f, 23f, 16f, 40)
            ShadowKind.CHIP -> ShadowSpec(4f, 6f, 8f, 12f, 12f, 35)
            ShadowKind.THEME_CHIP -> ShadowSpec(2f, 4f, 4f, 6f, 8f, 30)
            ShadowKind.ORB -> ShadowSpec(0f, 0f, 4f, 6f, 8f, 30)
        }
        val dark = theme == AppTheme.OBSIDIAN || theme == AppTheme.HARDWARE
        return when {
            kind == ShadowKind.ORB || kind == ShadowKind.THEME_CHIP -> {
                if (theme == AppTheme.FRONT_DEPTH) base.copy(dx = base.dx + 2f, dy = base.dy + 2f) else base
            }
            dark && (kind == ShadowKind.CARD || kind == ShadowKind.BUTTON || kind == ShadowKind.POWER) ->
                base.copy(blur = 18f, alphaPercent = 38)
            theme == AppTheme.FRONT_DEPTH ->
                base.copy(dx = base.dx + 2f, dy = base.dy + 2f, blur = 20f, alphaPercent = 45)
            else -> base
        }
    }

    /** Ekstrusi bawah tombol power V3-B: Obsidian 14, Hardware 16, Front Depth 15. */
    private fun powerSideBottom(theme: AppTheme): Float = when (theme) {
        AppTheme.OBSIDIAN -> 14f
        AppTheme.HARDWARE -> 16f
        AppTheme.FRONT_DEPTH -> 15f
    }

    fun box(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        spec: ScaledShadowSpec
    ): ShadowBox {
        val faceRight = right - spec.sideRight
        val faceBottom = bottom - spec.sideBottom
        return ShadowBox(
            faceLeft = left,
            faceTop = top,
            faceRight = faceRight,
            faceBottom = faceBottom,
            shadowLeft = left + spec.dx,
            shadowTop = top + spec.dy,
            shadowRight = faceRight + spec.dx,
            shadowBottom = faceBottom + spec.dy
        )
    }
}
