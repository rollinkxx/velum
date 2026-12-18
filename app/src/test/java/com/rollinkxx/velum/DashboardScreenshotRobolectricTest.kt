package com.rollinkxx.velum

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Golden-image input for the three reference states; uploaded by the build workflow. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DashboardScreenshotRobolectricTest {

    @Test
    fun captureThreeStates() {
        val context = RuntimeEnvironment.getApplication()
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null)
        val width = (360 * context.resources.displayMetrics.density).toInt()
        val height = (800 * context.resources.displayMetrics.density).toInt()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)

        val out = File("build/outputs/ui-screenshots").apply { mkdirs() }
        render(root, out, "disconnected", ConnectionUiState.IDLE, false, "Tidak terlindungi", R.color.danger,
            "00:00", "otomatis", "Aktifkan Velum untuk melindungi koneksi Anda.", "SIAP DIAKTIFKAN", R.drawable.bg_pill_gold,
            "Belum ada telemetri", "—", "—", "—", "—", "—", "Aktifkan Velum",
            R.drawable.bg_power_button_off, R.drawable.bg_action_orb_off, 0f, 0f)
        render(root, out, "connecting", ConnectionUiState.CONNECTING, false, "Menyambung...", R.color.warning,
            "00:00", "mencari endpoint terbaik", "Mencari endpoint tercepat...", "MENUNGGU", R.drawable.bg_pill_gold,
            "Proses Koneksi", "—", "—", "—", "—", "—", "Menyambung...",
            R.drawable.bg_power_button_connecting, R.drawable.bg_action_orb_connecting, 50f, 50f)
        render(root, out, "connected", ConnectionUiState.IDLE, true, "Koneksi terlindungi", R.color.ok,
            "08:14:42", "162.159.192.1:2408", "Velum aktif · lalu lintas aman.", "TERLINDUNGI",
            R.drawable.bg_pill_green, "LIVE TELEMETRY", "2,4 MB/s", "384 KB/s", "128,6 MB", "104,2 MB", "24,4 MB",
            "Putuskan", R.drawable.bg_power_button_connected, R.drawable.bg_action_orb_connected, 70f, 30f)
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
        actionOrbBackground: Int,
        downWeight: Float,
        upWeight: Float
    ) {
        val context = root.context
        root.findViewById<PremiumOrbView>(R.id.statusIcon).setState(phase, up)
        root.findViewById<TextView>(R.id.status).text = status
        root.findViewById<TextView>(R.id.statusDot).setTextColor(ContextCompat.getColor(context, dot))
        root.findViewById<TextView>(R.id.duration).text = duration
        root.findViewById<TextView>(R.id.endpoint).text = endpoint
        root.findViewById<TextView>(R.id.message).text = message
        root.findViewById<TextView>(R.id.statePill).apply {
            text = pill
            setBackgroundResource(pillBackground)
        }
        root.findViewById<TextView>(R.id.device).text = "Infinix X6833B"
        root.findViewById<TextView>(R.id.version).text = "VELUM 1.0.17"
        root.findViewById<TextView>(R.id.liveCardTitle).text = cardTitle
        root.findViewById<TextView>(R.id.liveStateLabel).text = if (up) "● LIVE · 60 dtk" else "● PAUSED · 60 dtk"
        root.findViewById<View>(R.id.trafficGraph)?.let { view ->
            val graph = view as PrismTrafficView
            graph.clearSamples()
            if (up) {
                repeat(12) { index ->
                    graph.addSample((index + 1) * 110_000L, (index % 4 + 1) * 38_000L)
                }
            }
        }
        root.findViewById<TextView>(R.id.liveBadge).setTextColor(
            ContextCompat.getColor(context, if (cardTitle == "Proses Koneksi") R.color.warning else R.color.ok)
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
            root.findViewById<TextView>(R.id.rxAverage).text =
                context.getString(R.string.ui_average_value, VelumFormat.formatRate(stats.averageDownload))
            root.findViewById<TextView>(R.id.txAverage).text =
                context.getString(R.string.ui_average_value, VelumFormat.formatRate(stats.averageUpload))
        } else {
            root.findViewById<TextView>(R.id.rxPeak).setText(R.string.ui_peak_placeholder)
            root.findViewById<TextView>(R.id.txPeak).setText(R.string.ui_peak_placeholder)
            root.findViewById<TextView>(R.id.rxAverage).setText(R.string.ui_average_placeholder)
            root.findViewById<TextView>(R.id.txAverage).setText(R.string.ui_average_placeholder)
        }
        root.findViewById<TextView>(R.id.totalRxValue)?.text = rxTotal
        root.findViewById<TextView>(R.id.totalTxValue)?.text = txTotal
        (root.findViewById<View>(R.id.liveBarDown).layoutParams as LinearLayout.LayoutParams).weight = downWeight
        (root.findViewById<View>(R.id.liveBarUp).layoutParams as LinearLayout.LayoutParams).weight = upWeight
        root.findViewById<Button>(R.id.action).apply {
            text = action
            setBackgroundResource(actionBackground)
        }
        root.findViewById<ImageView>(R.id.actionOrb).apply {
            setBackgroundResource(actionOrbBackground)
            setImageResource(if (cardTitle == "Proses Koneksi") R.drawable.ic_action_refresh else R.drawable.ic_action_power)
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
