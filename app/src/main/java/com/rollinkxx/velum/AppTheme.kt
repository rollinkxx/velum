package com.rollinkxx.velum

import android.annotation.SuppressLint
import android.content.Context
import android.util.TypedValue

/**
 * Tema aplikasi:
 * - [OBSIDIAN] — Obsidian Protocol dengan grafik garis dan kedalaman panel.
 * - [HARDWARE] — Hardware Console 3D dengan kartu PEMAKAIAN DATA varian C2.
 * - [FRONT_DEPTH] — C. Front Depth: slab kertas bertumpuk tanpa kemiringan.
 *
 * [DEFAULT] dipakai instalasi baru dan instalasi lama yang belum pernah memilih tema.
 * Urutan enum juga menjadi urutan dialog pemilih tema.
 */
enum class AppTheme(val key: String) {
    OBSIDIAN("obsidian"),
    HARDWARE("hardware"),
    FRONT_DEPTH("front_depth");

    companion object {
        val DEFAULT = HARDWARE

        fun fromKey(key: String?): AppTheme = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/**
 * Palet tema aktif. Seluruh nilai dibaca dari style tema (`Theme.Velum.Obsidian` /
 * `Theme.Velum.Hardware`) lewat atribut `velum*`, sehingga warna dan drawable tidak
 * pernah ditulis ganda di kode.
 */
class ThemePalette private constructor(
    val theme: AppTheme,
    val text: Int,
    val muted: Int,
    val line: Int,
    val accent: Int,
    val accentHi: Int,
    val onAccent: Int,
    val signal: Int,
    val down: Int,
    val up: Int,
    val danger: Int,
    val warn: Int,
    val surface: Int,
    val surfaceAlt: Int,
    val rootBg: Int,
    val panel: Int,
    val panelAlt: Int,
    val chip: Int,
    val orb: Int,
    val quick: Int,
    val reset: Int,
    val pillGold: Int,
    val pillGreen: Int,
    val buttonOff: Int,
    val buttonConnected: Int,
    val buttonConnecting: Int,
    val buttonDisconnecting: Int,
    val depthDown: Int,
    val depthRight: Int,
    val shadow: Int
) {
    val isHardware: Boolean get() = theme == AppTheme.HARDWARE
    val isObsidian: Boolean get() = theme == AppTheme.OBSIDIAN
    val isFrontDepth: Boolean get() = theme == AppTheme.FRONT_DEPTH

    /** Tema Front Depth memakai latar terang; tema lain gelap. */
    val isLight: Boolean get() = isFrontDepth

    /** Grafik garis hanya dipakai Obsidian; tema console memakai VU ladder + LCD. */
    val usesGraph: Boolean get() = isObsidian

    /** Telemetri console (LCD + VU ladder + dua chip ARUS DATA) dipakai Hardware & C. */
    val usesConsoleTelemetry: Boolean get() = !isObsidian

    /** Warna teks tombol utama per state; face V3-B gelap (Obsidian/Hardware) atau kertas (Front Depth). */
    fun actionText(context: Context, state: ConnectionUiState, tunnelUp: Boolean): Int {
        val connected = state == ConnectionUiState.IDLE && tunnelUp
        return when (theme) {
            AppTheme.HARDWARE -> text
            AppTheme.OBSIDIAN -> context.getColor(
                if (connected) R.color.obsidian_action_connected_text else R.color.obsidian_action_off_text
            )
            AppTheme.FRONT_DEPTH -> context.getColor(
                if (connected) R.color.fd_action_connected_text else R.color.fd_action_off_text
            )
        }
    }

    fun buttonBackground(state: ConnectionUiState, tunnelUp: Boolean): Int = when (state) {
        ConnectionUiState.CONNECTING -> buttonConnecting
        ConnectionUiState.DISCONNECTING -> buttonDisconnecting
        ConnectionUiState.IDLE -> if (tunnelUp) buttonConnected else buttonOff
    }

    /** Warna titik status: tetap semantik (hijau/amber/merah) di kedua tema. */
    fun statusColor(state: ConnectionUiState, tunnelUp: Boolean): Int = when (state) {
        ConnectionUiState.CONNECTING -> warn
        ConnectionUiState.DISCONNECTING -> danger
        ConnectionUiState.IDLE -> if (tunnelUp) signal else danger
    }

    companion object {
        private val ATTRS = intArrayOf(
            R.attr.velumText,
            R.attr.velumMuted,
            R.attr.velumLine,
            R.attr.velumAccent,
            R.attr.velumAccentHi,
            R.attr.velumOnAccent,
            R.attr.velumSignal,
            R.attr.velumDown,
            R.attr.velumUp,
            R.attr.velumDanger,
            R.attr.velumWarn,
            R.attr.velumSurface,
            R.attr.velumSurfaceAlt,
            R.attr.velumRootBg,
            R.attr.velumPanel,
            R.attr.velumPanelAlt,
            R.attr.velumChip,
            R.attr.velumOrb,
            R.attr.velumQuick,
            R.attr.velumReset,
            R.attr.velumPillGold,
            R.attr.velumPillGreen,
            R.attr.velumButtonOff,
            R.attr.velumButtonConnected,
            R.attr.velumButtonConnecting,
            R.attr.velumButtonDisconnecting,
            R.attr.velumDepthDown,
            R.attr.velumDepthRight,
            R.attr.velumShadow
        )

        // Atribut disusun dinamis (bukan array `R.styleable`), jadi pemeriksaan
        // tipe resource lint tidak berlaku di sini.
        @SuppressLint("ResourceType")
        fun of(context: Context): ThemePalette {
            val ta = context.theme.obtainStyledAttributes(ATTRS)
            try {
                val rootBg = ta.getResourceId(13, 0)
                // Tema ditentukan oleh drawable akar yang benar-benar terpasang pada
                // konteks ini, bukan oleh nilai Prefs, supaya wrapper tema di test
                // tetap konsisten dengan tampilan.
                val theme = when (rootBg) {
                    R.drawable.bg_console_root -> AppTheme.HARDWARE
                    R.drawable.bg_front_depth_root -> AppTheme.FRONT_DEPTH
                    else -> AppTheme.OBSIDIAN
                }
                val density = context.resources.displayMetrics.density
                fun color(index: Int, fallback: Int): Int = ta.getColor(index, context.getColor(fallback))
                fun dp(value: Int): Int = (value * density).toInt()
                return ThemePalette(
                    theme = theme,
                    text = color(0, R.color.prism_text),
                    muted = color(1, R.color.prism_muted),
                    line = color(2, R.color.prism_line),
                    accent = color(3, R.color.prism_gold),
                    accentHi = color(4, R.color.prism_champagne),
                    onAccent = color(5, R.color.prism_ink),
                    signal = color(6, R.color.prism_jade),
                    down = color(7, R.color.prism_ice),
                    up = color(8, R.color.prism_gold),
                    danger = color(9, R.color.prism_danger),
                    warn = color(10, R.color.prism_amber),
                    surface = color(11, R.color.prism_panel),
                    surfaceAlt = color(12, R.color.prism_panel_2),
                    rootBg = rootBg,
                    panel = ta.getResourceId(14, R.drawable.bg_prism_panel),
                    panelAlt = ta.getResourceId(15, R.drawable.bg_prism_panel_alt),
                    chip = ta.getResourceId(16, R.drawable.bg_prism_chip),
                    orb = ta.getResourceId(17, R.drawable.bg_prism_orb),
                    quick = ta.getResourceId(18, R.drawable.bg_prism_quick),
                    reset = ta.getResourceId(19, R.drawable.bg_prism_reset),
                    pillGold = ta.getResourceId(20, R.drawable.bg_pill_gold),
                    pillGreen = ta.getResourceId(21, R.drawable.bg_pill_green),
                    buttonOff = ta.getResourceId(22, R.drawable.bg_power_button_off),
                    buttonConnected = ta.getResourceId(23, R.drawable.bg_power_button_connected),
                    buttonConnecting = ta.getResourceId(24, R.drawable.bg_power_button_connecting),
                    buttonDisconnecting = ta.getResourceId(25, R.drawable.bg_power_button_disconnecting),
                    depthDown = ta.getDimensionPixelSize(26, dp(13)),
                    depthRight = ta.getDimensionPixelSize(27, dp(7)),
                    shadow = color(28, R.color.prism_ink)
                )
            } finally {
                ta.recycle()
            }
        }

        /** Warna dari atribut tema; dipakai layar tanpa `ThemePalette` penuh. */
        fun colorOf(context: Context, attr: Int, fallback: Int): Int {
            val value = TypedValue()
            return if (context.theme.resolveAttribute(attr, value, true)) value.data else context.getColor(fallback)
        }
    }
}
