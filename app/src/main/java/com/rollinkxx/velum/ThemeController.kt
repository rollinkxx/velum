package com.rollinkxx.velum

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.roundToInt

/**
 * Menghubungkan [AppTheme] ke Activity dan view. Tema diterapkan lewat `setTheme()`
 * sebelum `setContentView()`, jadi seluruh warna/drawable/tipografi diwarisi dari
 * style tema (lihat `values/themes.xml` dan `values/type.xml`). Kelas ini hanya
 * menangani hal yang tidak bisa deklaratif: visibilitas blok khas tema, warna
 * dinamis (status/tombol/pill), dan pemilih tema di chip kanan atas.
 */
object ThemeController {

    /** Dialog terakhir; dipakai uji instrumentasi agar tidak bergantung pada injeksi input. */
    @VisibleForTesting
    @Volatile
    internal var lastDialog: AlertDialog? = null

    /** Seam test: mengganti penyimpanan terenkripsi dengan FakeSharedPreferences. */
    internal var prefsOverride: Prefs? = null

    private fun prefs(context: Context): Prefs = prefsOverride ?: Prefs.of(context)

    fun activeTheme(context: Context): AppTheme = try {
        prefs(context).theme
    } catch (_: Exception) {
        // Keystore/penyimpanan bermasalah: UI tetap bisa tampil dengan tema default.
        AppTheme.DEFAULT
    }

    fun styleRes(theme: AppTheme): Int = when (theme) {
        AppTheme.OBSIDIAN -> R.style.Theme_Velum_Obsidian
        AppTheme.HARDWARE -> R.style.Theme_Velum_Hardware
        AppTheme.FRONT_DEPTH -> R.style.Theme_Velum_FrontDepth
    }

    fun dialogStyleRes(theme: AppTheme): Int = when (theme) {
        AppTheme.OBSIDIAN -> R.style.Theme_Velum_Dialog
        AppTheme.HARDWARE -> R.style.Theme_Velum_Dialog_Hardware
        AppTheme.FRONT_DEPTH -> R.style.Theme_Velum_Dialog_FrontDepth
    }

    /** Bilah sistem transparan; ikon gelap pada tema terang Front Depth. */
    fun applySystemBars(activity: Activity) {
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        @Suppress("DEPRECATION")
        activity.window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        activity.window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            activity.window.isStatusBarContrastEnforced = false
            activity.window.isNavigationBarContrastEnforced = false
        }
        val light = activeTheme(activity) == AppTheme.FRONT_DEPTH
        WindowInsetsControllerCompat(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }

    /**
     * Menyiapkan chip nama tema di kanan atas: teks mengikuti tema aktif dan klik
     * membuka dialog single-choice. Pemilihan disimpan ke [Prefs] lalu Activity
     * dibuat ulang supaya seluruh layar memakai tema baru.
     */
    fun bindThemeChip(
        activity: AppCompatActivity,
        chip: TextView,
        hitTarget: View? = null,
        onBeforeRecreate: (AppTheme) -> Unit = {}
    ) {
        val active = activeTheme(activity)
        renderChip(chip, active)
        chip.setOnClickListener {
            showThemeDialog(activity, chip, onBeforeRecreate)
        }
        // Frame visual chip <=36dp; wrapper transparan 48dp menjaga touch target.
        hitTarget?.apply {
            isClickable = true
            setOnClickListener { chip.performClick() }
        }
    }

    fun chipLabel(context: Context, theme: AppTheme): String = context.getString(
        when (theme) {
            AppTheme.OBSIDIAN -> R.string.ui_theme_tag_obsidian
            AppTheme.HARDWARE -> R.string.ui_theme_tag_hardware
            AppTheme.FRONT_DEPTH -> R.string.ui_theme_tag_front_depth
        }
    )

    private fun renderChip(chip: TextView, theme: AppTheme) {
        chip.text = chipLabel(chip.context, theme)
        chip.contentDescription = chip.context.getString(R.string.cd_theme_chip)
    }

    private fun showThemeDialog(
        activity: AppCompatActivity,
        chip: TextView,
        onBeforeRecreate: (AppTheme) -> Unit
    ) {
        val active = activeTheme(activity)
        val themes = AppTheme.entries
        val labels = themes.map { nameOf(activity, it) }.toTypedArray()
        val dialog = AlertDialog.Builder(activity, dialogStyleRes(active))
            .setTitle(R.string.theme_dialog_title)
            .setSingleChoiceItems(labels, themes.indexOf(active)) { dialog, which ->
                dialog.dismiss()
                val chosen = themes.getOrNull(which) ?: return@setSingleChoiceItems
                if (chosen == active) return@setSingleChoiceItems
                if (!persist(activity, chosen)) return@setSingleChoiceItems
                renderChip(chip, chosen)
                onBeforeRecreate(chosen)
                activity.recreate()
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .create()
        lastDialog = dialog
        // Referensi ini hanya untuk membaca dialog yang sedang hidup; tanpa pelepasan,
        // Activity pemilik dialog tertahan sampai proses mati.
        dialog.setOnDismissListener {
            if (lastDialog === dialog) lastDialog = null
        }
        dialog.show()
    }

    private fun nameOf(context: Context, theme: AppTheme): String = context.getString(
        when (theme) {
            AppTheme.OBSIDIAN -> R.string.theme_name_obsidian
            AppTheme.HARDWARE -> R.string.theme_name_hardware
            AppTheme.FRONT_DEPTH -> R.string.theme_name_front_depth
        }
    )

    private fun persist(activity: Activity, theme: AppTheme): Boolean = try {
        prefs(activity).theme = theme
        true
    } catch (_: Exception) {
        Toast.makeText(activity, R.string.theme_saved_failed, Toast.LENGTH_LONG).show()
        false
    }

    /** Blok dashboard murni per tema; dipakai [applyDashboard] dan diuji di JVM. */
    internal data class DashboardBlocks(
        val statusIcon: Boolean,
        val graph: Boolean,
        val speeds: Boolean,
        val liveBar: Boolean,
        val ledgerMeta: Boolean,
        val console: Boolean,
        val liveWindow: Boolean,
        val arus: Boolean
    )

    internal fun dashboardBlocks(theme: AppTheme): DashboardBlocks {
        val graph = theme == AppTheme.OBSIDIAN || theme == AppTheme.FRONT_DEPTH
        return DashboardBlocks(
            statusIcon = theme != AppTheme.FRONT_DEPTH,
            graph = graph,
            speeds = graph,
            liveBar = graph,
            ledgerMeta = theme == AppTheme.OBSIDIAN,
            console = theme == AppTheme.HARDWARE,
            liveWindow = theme == AppTheme.HARDWARE,
            arus = theme == AppTheme.HARDWARE || theme == AppTheme.FRONT_DEPTH
        )
    }

    /**
     * Menyalakan blok yang khas tema: grafik garis + baris ARUS DATA/STATUS untuk
     * Obsidian, VU ladder/LCD + dua chip ARUS DATA untuk Hardware, dan grafik +
     * dua chip UNDUH/UNGGAH tanpa orb/STATUS untuk Front Depth. Celah bawah tema
     * Hardware disetel 9dp sesuai varian C2.
     */
    fun applyDashboard(root: View, palette: ThemePalette) {
        fun show(id: Int, visible: Boolean) {
            root.findViewById<View>(id)?.visibility = if (visible) View.VISIBLE else View.GONE
        }
        val blocks = dashboardBlocks(palette.theme)
        show(R.id.statusIcon, blocks.statusIcon)
        show(R.id.trafficGraph, blocks.graph)
        show(R.id.speedsRow, blocks.speeds)
        show(R.id.liveBar, blocks.liveBar)
        show(R.id.ledgerMeta, blocks.ledgerMeta)
        show(R.id.telemetryConsole, blocks.console)
        show(R.id.liveWindow, blocks.liveWindow)
        show(R.id.arusRow, blocks.arus)

        root.findViewById<TextView>(R.id.themeChip)?.let { chip ->
            chip.text = chipLabel(chip.context, palette.theme)
        }

        root.findViewById<View>(R.id.quickActions)?.let { quick ->
            val params = quick.layoutParams as? ViewGroup.MarginLayoutParams ?: return@let
            val density = root.resources.displayMetrics.density
            params.topMargin = when {
                palette.isHardware -> root.resources.getDimensionPixelSize(R.dimen.console_quick_gap)
                palette.isFrontDepth -> (8 * density).roundToInt()
                else -> (4 * density).roundToInt()
            }
            quick.layoutParams = params
        }

        if (palette.isFrontDepth) {
            // Slab C mengekstrusi 13dp ke bawah; teks diberi jarak agar tidak
            // tertutup bayangan ekstrusi.
            val bottom = palette.depthDown + (2 * root.resources.displayMetrics.density).roundToInt()
            val padH = root.resources.getDimensionPixelSize(R.dimen.console_pad_h)
            root.findViewById<View>(R.id.liveCard)?.let {
                it.setPadding(padH, it.paddingTop, padH, bottom)
            }
            root.findViewById<View>(R.id.totalCard)?.let {
                it.setPadding(padH, it.paddingTop, padH, bottom)
            }
        }

        root.findViewById<PremiumOrbView>(R.id.statusIcon)?.applyPalette(palette)
        root.findViewById<PrismTrafficView>(R.id.trafficGraph)?.applyPalette(palette)
        root.findViewById<LedLadderView>(R.id.rxLadder)?.applyPalette(palette, down = true)
        root.findViewById<LedLadderView>(R.id.txLadder)?.applyPalette(palette, down = false)

        applyExtrusionInsets(root)
        applyActionLabelPadding(root, palette)
        root.findViewById<ShadowLinearLayout>(R.id.content)?.bindShadows(palette, ROOT_SHADOWS)
        root.findViewById<ShadowLinearLayout>(R.id.liveCard)?.bindShadows(palette, LIVE_CARD_SHADOWS)
        DashboardLayoutTuner.apply(root, palette.theme)
    }

    /**
     * Teks di-center pada kotak view, sedangkan muka tombol terekstrusi ke kanan
     * dan bawah. Padding sebesar ekstrusi membuat pusat teks berimpit dengan
     * pusat muka yang terlihat.
     */
    internal fun applyExtrusionInsets(root: View) {
        fun inset(ids: List<Int>, rightAttr: Int, bottomAttr: Int) {
            val right = dimension(root, rightAttr)
            val bottom = dimension(root, bottomAttr)
            for (id in ids) {
                val view = root.findViewById<View>(id) ?: continue
                view.setPadding(
                    view.paddingLeft,
                    view.paddingTop,
                    view.paddingRight + right,
                    view.paddingBottom + bottom
                )
            }
        }
        inset(listOf(R.id.action), R.attr.velumActionInsetRight, R.attr.velumActionInsetBottom)
        inset(
            listOf(R.id.testAction, R.id.settingsAction),
            R.attr.velumQuickInsetRight,
            R.attr.velumQuickInsetBottom
        )
        inset(listOf(R.id.reset), R.attr.velumResetInsetRight, R.attr.velumResetInsetBottom)
        inset(
            listOf(R.id.arusDownChip, R.id.arusUpChip),
            R.attr.velumArusInsetRight,
            R.attr.velumArusInsetBottom
        )
    }

    /**
     * Label tombol power V3-B tidak boleh menabrak detail drawable: bar LED
     * Hardware di strip bawah (paddingBottom >=16dp) dan tab indeks Front Depth
     * di tepi atas (paddingTop >=12dp). Nilai lain dibiarkan apa adanya.
     */
    private fun applyActionLabelPadding(root: View, palette: ThemePalette) {
        val action = root.findViewById<View>(R.id.action) ?: return
        val density = root.resources.displayMetrics.density
        val minTop = if (palette.isFrontDepth) (12 * density).roundToInt() else action.paddingTop
        val minBottom = if (palette.isHardware) (16 * density).roundToInt() else action.paddingBottom
        action.setPadding(
            action.paddingLeft,
            maxOf(action.paddingTop, minTop),
            action.paddingRight,
            maxOf(action.paddingBottom, minBottom)
        )
    }

    /** Target bayangan di luar kartu; kartu sendiri menangani isi gelapnya. */
    private val ROOT_SHADOWS = listOf(
        R.id.liveCard to ShadowKind.CARD,
        R.id.totalCard to ShadowKind.CARD,
        R.id.action to ShadowKind.POWER,
        R.id.testAction to ShadowKind.BUTTON,
        R.id.settingsAction to ShadowKind.BUTTON,
        R.id.reset to ShadowKind.BUTTON,
        R.id.endpointChip to ShadowKind.CHIP,
        R.id.statePill to ShadowKind.CHIP,
        R.id.themeChip to ShadowKind.THEME_CHIP,
        R.id.statusIcon to ShadowKind.ORB
    )

    /** Chip dan LCD berada di atas muka kartu, jadi bayangannya digambar oleh kartu. */
    private val LIVE_CARD_SHADOWS = listOf(
        R.id.arusDownChip to ShadowKind.CHIP,
        R.id.arusUpChip to ShadowKind.CHIP,
        R.id.rxLcdFrame to ShadowKind.CHIP,
        R.id.txLcdFrame to ShadowKind.CHIP
    )

    private fun dimension(root: View, attr: Int): Int {
        val value = TypedValue()
        if (!root.context.theme.resolveAttribute(attr, value, true)) return 0
        return TypedValue.complexToDimensionPixelSize(value.data, root.resources.displayMetrics)
    }
}
