package com.rollinkxx.velum

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileOutputStream
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Menghasilkan screenshot tiga state untuk artifact CI. Ini bukan pengganti
 * pengujian koneksi: nilai state diatur langsung pada view untuk validasi visual.
 */
@RunWith(AndroidJUnit4::class)
class DashboardScreenshotTest {

    @Test
    fun captureThreeStates() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                capture(activity, "disconnected", ConnectionUiState.IDLE, false) {
                    bind(
                        it,
                        status = "Tidak tersambung",
                        dot = R.color.danger,
                        duration = "00:00",
                        endpoint = "belum dipilih",
                        message = "Tekan Sambung untuk mulai.",
                        pill = "SAMBUNGKAN",
                        pillBackground = R.drawable.bg_pill_gold,
                        cardTitle = "Status Koneksi",
                        download = "—",
                        upload = "—",
                        total = "—",
                        rxTotal = "—",
                        txTotal = "—",
                        action = "Sambungkan",
                        actionBackground = R.drawable.bg_power_button_off,
                        actionOrbBackground = R.drawable.bg_action_orb_off
                    )
                }
                capture(activity, "connecting", ConnectionUiState.CONNECTING, false) {
                    bind(
                        it,
                        status = "Menyambung...",
                        dot = R.color.warning,
                        duration = "00:00",
                        endpoint = "mencari endpoint terbaik",
                        message = "Mencari endpoint tercepat...",
                        pill = "MENUNGGU",
                        pillBackground = R.drawable.bg_pill_gold,
                        cardTitle = "Proses Koneksi",
                        download = "—",
                        upload = "—",
                        total = "—",
                        rxTotal = "—",
                        txTotal = "—",
                        action = "Menyambung...",
                        actionBackground = R.drawable.bg_power_button_connecting,
                        actionOrbBackground = R.drawable.bg_action_orb_connecting
                    )
                }
                capture(activity, "connected", ConnectionUiState.IDLE, true) {
                    bind(
                        it,
                        status = "Terhubung",
                        dot = R.color.ok,
                        duration = "08:14:42",
                        endpoint = "162.159.192.1:2408",
                        message = "Tunnel tersambung. Memverifikasi lalu lintas...",
                        pill = "AKTIF",
                        pillBackground = R.drawable.bg_pill_green,
                        cardTitle = "Transfer Data",
                        download = "2,4 MB/s",
                        upload = "384 KB/s",
                        total = "128,6 MB",
                        rxTotal = "104,2 MB",
                        txTotal = "24,4 MB",
                        action = "Putuskan",
                        actionBackground = R.drawable.bg_power_button_connected,
                        actionOrbBackground = R.drawable.bg_action_orb_connected
                    )
                }
            }
        }
    }

    private fun capture(
        activity: MainActivity,
        name: String,
        phase: ConnectionUiState,
        up: Boolean,
        bind: (MainActivity) -> Unit
    ) {
        activity.findViewById<StatusOrbView>(R.id.statusIcon).setState(phase, up)
        bind(activity)
        val root = activity.findViewById<View>(R.id.root)
        if (root.width <= 0 || root.height <= 0) {
            val dm = activity.resources.displayMetrics
            root.measure(
                View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        }
        if (root.width <= 0 || root.height <= 0) return
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val dir = File(activity.filesDir, "ui-screenshots").apply { mkdirs() }
        val file = File(dir, "$name.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        android.util.Log.i("DashboardScreenshot", "saved ${file.absolutePath} ${bitmap.width}x${bitmap.height}")
        // Salin ke Download sebelum Gradle mencopot paket debug; artifact CI diambil dari sana.
        val command = "run-as ${activity.packageName} cat files/ui-screenshots/$name.png > /sdcard/Download/velum-$name.png"
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        java.io.FileInputStream(pfd.fileDescriptor).use { it.readBytes() }
        pfd.close()
    }

    private fun bind(
        activity: MainActivity,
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
        actionOrbBackground: Int
    ) {
        activity.findViewById<TextView>(R.id.status).apply {
            text = status
            setTextColor(ContextCompat.getColor(activity, R.color.fg))
        }
        activity.findViewById<TextView>(R.id.statusDot).setTextColor(ContextCompat.getColor(activity, dot))
        activity.findViewById<TextView>(R.id.duration).text = duration
        activity.findViewById<TextView>(R.id.endpoint).text = endpoint
        activity.findViewById<TextView>(R.id.message).text = message
        activity.findViewById<TextView>(R.id.statePill).apply {
            text = pill
            setBackgroundResource(pillBackground)
            setTextColor(ContextCompat.getColor(activity, R.color.fg))
        }
        activity.findViewById<TextView>(R.id.liveCardTitle).text = cardTitle
        activity.findViewById<TextView>(R.id.liveBadge).setTextColor(
            ContextCompat.getColor(activity, if (cardTitle == "Proses Koneksi") R.color.warning else R.color.ok)
        )
        activity.findViewById<TextView>(R.id.rxSpeed).text = download
        activity.findViewById<TextView>(R.id.txSpeed).text = upload
        activity.findViewById<TextView>(R.id.totalTransfer).text = total
        activity.findViewById<TextView>(R.id.rxTotal).text = rxTotal
        activity.findViewById<TextView>(R.id.txTotal).text = txTotal
        val barDown = activity.findViewById<View>(R.id.liveBarDown)
        val barUp = activity.findViewById<View>(R.id.liveBarUp)
        val (downWeight, upWeight) = when (cardTitle) {
            "Transfer Data" -> 70f to 30f
            "Proses Koneksi" -> 50f to 50f
            else -> 0f to 0f
        }
        (barDown.layoutParams as android.widget.LinearLayout.LayoutParams).weight = downWeight
        (barUp.layoutParams as android.widget.LinearLayout.LayoutParams).weight = upWeight
        barDown.requestLayout()
        activity.findViewById<Button>(R.id.action).apply {
            text = action
            setBackgroundResource(actionBackground)
            setTextColor(ContextCompat.getColor(activity, R.color.gold_bright))
        }
        activity.findViewById<ImageView>(R.id.actionOrb).apply {
            setBackgroundResource(actionOrbBackground)
            setImageResource(if (cardTitle == "Proses Koneksi") R.drawable.ic_action_refresh else R.drawable.ic_action_power)
            setColorFilter(ContextCompat.getColor(activity, R.color.gold_bright))
        }
    }
}
