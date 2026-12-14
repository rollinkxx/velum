package com.rollinkxx.velum

import android.content.Intent
import android.content.pm.PackageManager
import android.net.NetworkInterface
import android.net.TrafficStats
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.wireguard.android.backend.Tunnel
import java.util.Collections

/**
 * Dashboard Velum dengan satu kontrol power untuk seluruh aksi koneksi.
 * Statistik berasal dari penghitung interface TUN WireGuard; jika tidak tersedia,
 * UI menampilkan "—" dan tidak mengganti nilainya dengan perkiraan.
 */
class MainActivity : AppCompatActivity(), VelumController.Ui {

    private lateinit var statusView: TextView
    private lateinit var endpointView: TextView
    private lateinit var messageView: TextView
    private lateinit var actionButton: Button
    private lateinit var actionHintView: TextView
    private lateinit var durationView: TextView
    private lateinit var rxSpeedView: TextView
    private lateinit var txSpeedView: TextView
    private lateinit var rxTotalView: TextView
    private lateinit var txTotalView: TextView
    private lateinit var versionView: TextView
    private lateinit var deviceView: TextView
    private lateinit var trafficGraph: TrafficGraphView
    private lateinit var controller: VelumController

    private val mainHandler = Handler(Looper.getMainLooper())
    private val trafficCounter = VelumTrafficAccumulator()
    private var trafficSessionActive = false
    private var trafficInterface: String? = null
    private var trafficAvailable = false
    private var lastTrafficReading = trafficCounter.snapshot()

    private val dashboardTicker = object : Runnable {
        override fun run() {
            updateDashboard()
            mainHandler.postDelayed(this, DASHBOARD_REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        VelumInsets.applySystemBars(findViewById(R.id.root))

        statusView = findViewById(R.id.status)
        endpointView = findViewById(R.id.endpoint)
        messageView = findViewById(R.id.message)
        actionButton = findViewById(R.id.action)
        actionHintView = findViewById(R.id.actionHint)
        durationView = findViewById(R.id.duration)
        rxSpeedView = findViewById(R.id.rxSpeed)
        txSpeedView = findViewById(R.id.txSpeed)
        rxTotalView = findViewById(R.id.rxTotal)
        txTotalView = findViewById(R.id.txTotal)
        versionView = findViewById(R.id.version)
        deviceView = findViewById(R.id.device)
        trafficGraph = findViewById(R.id.trafficGraph)

        controller = VelumController(this, this)
        actionButton.setOnClickListener { onAction() }
        refreshStaticInfo()
        controller.applyCurrentState()
    }

    override fun onResume() {
        super.onResume()
        controller.applyCurrentState()
        controller.refreshStateAsync { refreshStaticInfo() }
        mainHandler.removeCallbacks(dashboardTicker)
        mainHandler.post(dashboardTicker)
    }

    override fun onPause() {
        mainHandler.removeCallbacks(dashboardTicker)
        super.onPause()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(dashboardTicker)
        controller.destroy()
        super.onDestroy()
    }

    private fun onAction() {
        when {
            controller.busy -> controller.cancelConnect()
            controller.state == Tunnel.State.UP -> controller.disconnect()
            else -> startVpnOrConnect()
        }
    }

    private fun startVpnOrConnect() {
        val consent = controller.vpnIntent()
        if (consent == null) {
            controller.connect()
            return
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(consent, REQ_VPN)
        } catch (_: Exception) {
            setMessageRes(R.string.err_no_settings)
        }
    }

    @Deprecated("API 24; ActivityResult API tidak diperlukan untuk satu izin")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_VPN) return
        if (resultCode == RESULT_OK) controller.connect() else setMessageRes(R.string.err_vpn_denied)
    }

    override fun setBusy(state: ConnectionUiState) = render(controller.state)

    override fun setStatusText(resId: Int) {
        statusView.setText(resId)
        statusView.setTextColor(ContextCompat.getColor(this, R.color.accent))
    }

    override fun setMessageRes(resId: Int) {
        messageView.setText(resId)
    }

    override fun setMessage(text: String) {
        messageView.text = text
    }

    override fun setTestTextRes(resId: Int) = Unit

    override fun showTest(result: VelumTestResult?) = Unit

    override fun render(state: Tunnel.State) {
        val up = state == Tunnel.State.UP
        val busy = controller.connectionState != ConnectionUiState.IDLE
        statusView.setText(
            when (controller.connectionState) {
                ConnectionUiState.CONNECTING -> R.string.ui_status_connecting
                ConnectionUiState.DISCONNECTING -> R.string.ui_status_disconnecting
                ConnectionUiState.IDLE -> if (up) R.string.ui_status_connected else R.string.ui_status_off
            }
        )
        statusView.setTextColor(
            ContextCompat.getColor(
                this,
                when {
                    busy -> R.color.accent
                    up -> R.color.ok
                    else -> R.color.off
                }
            )
        )
        actionButton.isEnabled = true
        actionButton.text = if (busy) "…" else POWER_GLYPH
        actionButton.contentDescription = getString(
            when {
                busy -> R.string.ui_power_cancel
                up -> R.string.ui_power_disconnect
                else -> R.string.ui_power_connect
            }
        )
        actionHintView.setText(
            when {
                busy -> R.string.ui_power_cancel_hint
                up -> R.string.ui_power_disconnect_hint
                else -> R.string.ui_power_connect_hint
            }
        )
        if (up && !trafficSessionActive) beginTrafficSession()
        if (!up && trafficSessionActive) endTrafficSession()
        refreshStaticInfo()
        updateDashboard()
    }

    override fun onConnectedVisual() {
        beginTrafficSession()
        messageView.setText(R.string.ui_hint_connected)
    }

    override fun onDisconnectedVisual() {
        endTrafficSession()
        messageView.setText(R.string.ui_hint_off)
    }

    override fun refreshStaticInfo() {
        val endpoint = runCatching { Prefs.of(this).effectiveEndpoint }.getOrNull()
        endpointView.text = endpoint ?: getString(R.string.ui_endpoint_none)
        val packageInfo = if (Build.VERSION.SDK_INT >= 33) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }
        versionView.text = getString(R.string.ui_version_value, packageInfo.versionName ?: "—")
        val maker = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        deviceView.text = listOf(maker, model).filter { it.isNotBlank() }.distinct().joinToString(" ")
            .ifBlank { getString(R.string.value_none) }
    }

    private fun beginTrafficSession() {
        if (trafficSessionActive) return
        trafficSessionActive = true
        trafficInterface = findTunnelInterface()
        val counters = trafficInterface?.let(::readInterfaceCounters)
        trafficAvailable = counters != null && counters.first >= 0L && counters.second >= 0L
        trafficCounter.begin(
            counters?.first ?: TrafficStats.UNSUPPORTED,
            counters?.second ?: TrafficStats.UNSUPPORTED,
            SystemClock.elapsedRealtime()
        )
        lastTrafficReading = trafficCounter.snapshot()
        updateTrafficLabels(0L, 0L)
    }

    private fun endTrafficSession() {
        if (!trafficSessionActive) return
        trafficSessionActive = false
        trafficCounter.end()
        updateTrafficLabels(0L, 0L)
    }

    private fun updateDashboard() {
        val isUp = controller.state == Tunnel.State.UP
        if (isUp) {
            if (!trafficSessionActive) beginTrafficSession()
            val now = SystemClock.elapsedRealtime()
            val iface = findTunnelInterface()
            if (iface == null) {
                trafficAvailable = false
            } else {
                val counters = readInterfaceCounters(iface)
                if (iface != trafficInterface) {
                    trafficInterface = iface
                    trafficCounter.rebase(counters.first, counters.second, now)
                }
                val reading = trafficCounter.sample(counters.first, counters.second, now)
                if (reading != null) {
                    lastTrafficReading = reading
                    trafficAvailable = true
                } else {
                    trafficAvailable = false
                }
            }
            val startedAt = VelumTunnel.upSinceElapsedMs
            durationView.text = VelumFormat.formatDuration(
                if (startedAt > 0L) now - startedAt else 0L
            )
            if (trafficAvailable) {
                updateTrafficLabels(
                    lastTrafficReading.rxBytesPerSecond,
                    lastTrafficReading.txBytesPerSecond
                )
            } else {
                rxSpeedView.setText(R.string.value_none)
                txSpeedView.setText(R.string.value_none)
                rxTotalView.setText(R.string.value_none)
                txTotalView.setText(R.string.value_none)
                trafficGraph.addSample(0f, 0f)
            }
        } else {
            durationView.text = "00:00"
            if (trafficSessionActive) endTrafficSession()
            if (trafficAvailable) updateTrafficLabels(0L, 0L)
            else {
                rxSpeedView.setText(R.string.value_none)
                txSpeedView.setText(R.string.value_none)
                rxTotalView.setText(R.string.value_none)
                txTotalView.setText(R.string.value_none)
            }
        }
    }

    private fun updateTrafficLabels(downloadRate: Long, uploadRate: Long) {
        rxSpeedView.text = formatRate(downloadRate)
        txSpeedView.text = formatRate(uploadRate)
        rxTotalView.text = VelumFormat.formatBytes(lastTrafficReading.rxTotalBytes)
        txTotalView.text = VelumFormat.formatBytes(lastTrafficReading.txTotalBytes)
        trafficGraph.addSample(downloadRate.toFloat(), uploadRate.toFloat())
    }

    private fun formatRate(bytesPerSecond: Long): String =
        getString(R.string.ui_rate_suffix, VelumFormat.formatBytes(bytesPerSecond))

    private fun findTunnelInterface(): String? = runCatching {
        Collections.list(NetworkInterface.getNetworkInterfaces())
            .filter { it.isUp && (it.name.startsWith("tun") || it.name.startsWith("wg")) }
            .sortedBy { if (it.name.startsWith("tun")) 0 else 1 }
            .firstOrNull()
            ?.name
    }.getOrNull()

    private fun readInterfaceCounters(iface: String): Pair<Long, Long> = runCatching {
        TrafficStats.getRxBytes(iface) to TrafficStats.getTxBytes(iface)
    }.getOrDefault(TrafficStats.UNSUPPORTED to TrafficStats.UNSUPPORTED)

    private companion object {
        const val REQ_VPN = 1001
        const val DASHBOARD_REFRESH_MS = 1_000L
        const val POWER_GLYPH = "⏻"
    }
}
