package com.rollinkxx.velum

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Golden-image input for the three reference states; uploaded by the build workflow. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DashboardScreenshotRobolectricTest {

    @Test
    fun captureThreeStates() = captureAll(AppTheme.OBSIDIAN, "obsidian")

    @Test
    fun captureHardwareStates() = captureAll(AppTheme.HARDWARE, "hardware")

    @Test
    fun captureFrontDepthStates() = captureAll(AppTheme.FRONT_DEPTH, "front-depth")

    private fun captureAll(theme: AppTheme, suffix: String) {
        captureStates(theme, "$suffix-", 360, 800, 1.0f)
        captureStates(theme, "$suffix-360x640-f1.0-", 360, 640, 1.0f)
        captureStates(theme, "$suffix-360x800-f1.3-", 360, 800, 1.3f)
    }

    private fun captureStates(
        theme: AppTheme,
        suffix: String,
        widthDp: Int,
        heightDp: Int,
        fontScale: Float
    ) {
        val context = ThemeTestSupport.context(theme)
        val res = context.resources
        val original = android.content.res.Configuration(res.configuration)
        val originalScaled = res.displayMetrics.scaledDensity
        val config = android.content.res.Configuration(original).apply {
            this.fontScale = fontScale
            this.screenWidthDp = widthDp
            this.screenHeightDp = heightDp
        }
        res.updateConfiguration(config, res.displayMetrics)
        res.displayMetrics.scaledDensity = res.displayMetrics.density * fontScale
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        ThemeController.applyDashboard(root, ThemePalette.of(context))
        val width = (widthDp * context.resources.displayMetrics.density).toInt()
        val height = (heightDp * context.resources.displayMetrics.density).toInt()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)

        val out = File("build/outputs/ui-screenshots").apply { mkdirs() }
        val prefix = suffix
        render(root, out, prefix + "disconnected", ConnectionUiState.IDLE, false, "Tidak terlindungi", R.color.danger,
            "00:00", "otomatis", "Aktifkan Velum untuk melindungi koneksi Anda.", "SIAP DIAKTIFKAN", R.drawable.bg_pill_gold,
            "Belum ada telemetri", "—", "—", "—", "—", "—", "Aktifkan",
            R.drawable.bg_power_button_off, 0f, 0f)
        render(root, out, prefix + "connecting", ConnectionUiState.CONNECTING, false, "Menyambung...", R.color.warning,
            "00:00", "mencari endpoint terbaik", "Mencari endpoint tercepat...", "MENUNGGU", R.drawable.bg_pill_gold,
            "Proses Koneksi", "—", "—", "—", "—", "—", "Menyambung...",
            R.drawable.bg_power_button_connecting, 50f, 50f)
        render(root, out, prefix + "connected", ConnectionUiState.IDLE, true, "Koneksi terlindungi", R.color.ok,
            "08:14:42", "162.159.192.1:2408", "Koneksi aman dan terenkripsi", "TERLINDUNGI",
            R.drawable.bg_pill_green, "LIVE TELEMETRY", "2,4 MB/s", "384 KB/s", "128,6 MB", "104,2 MB", "24,4 MB",
            "Putuskan", R.drawable.bg_power_button_connected, 70f, 30f)
        res.updateConfiguration(original, res.displayMetrics)
        res.displayMetrics.scaledDensity = originalScaled
    }

    private fun render(
        root: View,
        out: File,
        name: String,
        phase: ConnectionUiState,
        up: Boolean,
        status: String,
        dot: Int,
        duration: String,
        endpoint: String,
        message: String,
        pill: String,
        pillBackground: Int,
        cardTitle: String,
        download: String,
        upload: String,
        total: String,
        rxTotal: String,
        txTotal: String,
        action: String,
        actionBackground: Int,
        downWeight: Float,
        upWeight: Float
    ) {
        val context = root.context
        val palette = ThemePalette.of(context)
        val theme = palette.theme
        root.findViewById<PremiumOrbView>(R.id.statusIcon).setState(phase, up)
        root.findViewById<TextView>(R.id.status).text = status
        root.findViewById<TextView>(R.id.statusDot).setTextColor(palette.statusColor(phase, up))
        root.findViewById<TextView>(R.id.duration).text = duration
        root.findViewById<TextView>(R.id.ledgerShare).text = if (up) "UNDUH 81% · UNGGAH 19%" else "—"
        root.findViewById<TextView>(R.id.ledgerStatus).text = if (up) "Aktif" else "Selesai"
        root.findViewById<TextView>(R.id.endpoint).text = endpoint
        root.findViewById<TextView>(R.id.message).text = message
        root.findViewById<TextView>(R.id.statePill).apply {
            text = pill
            setTextColor(if (up) palette.signal else palette.accent)
            setBackgroundResource(if (up) palette.pillGreen else palette.pillGold)
        }
        root.findViewById<TextView>(R.id.device).text = "Infinix X6833B"
        root.findViewById<TextView>(R.id.version).text =
            root.context.getString(R.string.ui_version_value, BuildConfig.VERSION_NAME)
        root.findViewById<TextView>(R.id.liveCardTitle).text = cardTitle
        root.findViewById<View>(R.id.trafficGraph)?.let { view ->
            val graph = view as PrismTrafficView
            graph.applyPalette(palette)
            graph.clearSamples()
            if (up) {
                repeat(12) { index ->
                    graph.addSample((index + 1) * 110_000L, (index % 4 + 1) * 38_000L)
                }
            }
        }
        root.findViewById<TextView>(R.id.liveBadge).setTextColor(
            if (cardTitle == "Proses Koneksi") palette.warn else palette.signal
        )
        root.findViewById<TextView>(R.id.rxSpeed).text = download
        root.findViewById<TextView>(R.id.txSpeed).text = upload
        root.findViewById<TextView>(R.id.totalTransfer).text = total
        val graph = root.findViewById<PrismTrafficView>(R.id.trafficGraph)
        val stats = graph.stats()
        if (stats.sampleCount > 0) {
            root.findViewById<TextView>(R.id.rxPeak).text =
                context.getString(R.string.ui_peak_value, VelumFormat.formatRate(stats.peakDownload))
            root.findViewById<TextView>(R.id.txPeak).text =
                context.getString(R.string.ui_peak_value, VelumFormat.formatRate(stats.peakUpload))
        } else {
            root.findViewById<TextView>(R.id.rxPeak).setText(R.string.ui_peak_placeholder)
            root.findViewById<TextView>(R.id.txPeak).setText(R.string.ui_peak_placeholder)
        }
        root.findViewById<TextView>(R.id.totalRxValue)?.text = rxTotal
        root.findViewById<TextView>(R.id.totalTxValue)?.text = txTotal
        (root.findViewById<View>(R.id.liveBarDown).layoutParams as LinearLayout.LayoutParams).weight = downWeight
        (root.findViewById<View>(R.id.liveBarUp).layoutParams as LinearLayout.LayoutParams).weight = upWeight
        root.findViewById<Button>(R.id.action).apply {
            text = action
            setTextColor(palette.actionText(context, phase, up))
            setBackgroundResource(palette.buttonBackground(phase, up))
        }
        // Telemetri tema Hardware Console 3D: LCD + VU ladder + dua chip ARUS DATA.
        val rxBytes = if (up) 2_400_000L else 0L
        val txBytes = if (up) 384_000L else 0L
        root.findViewById<TextView>(R.id.rxLcd).text = download
        root.findViewById<TextView>(R.id.txLcd).text = upload
        root.findViewById<LedLadderView>(R.id.rxLadder)
            .applyPalette(palette, down = true)
            .setRates(rxBytes, if (up) 3_100_000L else 0L)
        root.findViewById<LedLadderView>(R.id.txLadder)
            .applyPalette(palette, down = false)
            .setRates(txBytes, if (up) 520_000L else 0L)
        root.findViewById<TextView>(R.id.arusDownValue).text = if (up) "93%" else "—"
        root.findViewById<TextView>(R.id.arusUpValue).text = if (up) "7%" else "—"
        root.findViewById<TextView>(R.id.peakLine).text = if (up) {
            root.context.getString(R.string.ui_peak_line_format, download, upload)
        } else {
            root.context.getString(R.string.ui_peak_line)
        }
        root.requestLayout()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream(File(out, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
