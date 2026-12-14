package com.rollinkxx.velum

import android.content.Intent
import java.net.NetworkInterface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Button
import java.io.File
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
        if (up && !VelumTrafficSession.snapshot().active) beginTrafficSession()
        if (!up && VelumTrafficSession.snapshot().active) endTrafficSession()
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
        @Suppress("DEPRECATION")
        val packageInfo = packageManager.getPackageInfo(packageName, 0)
        versionView.text = getString(R.string.ui_version_value, packageInfo.versionName ?: "—")
        val maker = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        deviceView.text = listOf(maker, model).filter { it.isNotBlank() }.distinct().joinToString(" ")
            .ifBlank { getString(R.string.value_none) }
    }

    private fun beginTrafficSession() {
        val iface = findTunnelInterface()
        val counters = iface?.let(::readInterfaceCounters)
        VelumTrafficSession.begin(
            iface,
            counters?.first ?: -1L,
            counters?.second ?: -1L,
            SystemClock.elapsedRealtime()
        )
    }

    private fun endTrafficSession() {
        VelumTrafficSession.end()
    }

    private fun updateDashboard() {
        val isUp = controller.state == Tunnel.State.UP
        var session = VelumTrafficSession.snapshot()
        if (isUp) {
            if (!session.active) {
                beginTrafficSession()
                session = VelumTrafficSession.snapshot()
            }
            val iface = findTunnelInterface()
            val counters = iface?.let(::readInterfaceCounters)
            VelumTrafficSession.update(
                iface,
                counters?.first ?: -1L,
                counters?.second ?: -1L,
                SystemClock.elapsedRealtime()
            )
            session = VelumTrafficSession.snapshot()
            val now = SystemClock.elapsedRealtime()
            val startedAt = VelumTunnel.upSinceElapsedMs
            durationView.text = VelumFormat.formatDuration(
                if (startedAt > 0L) now - startedAt else 0L
            )
            if (session.available) {
                updateTrafficLabels(
                    session.reading,
                    session.reading.rxBytesPerSecond,
                    session.reading.txBytesPerSecond
                )
            } else {
                showUnavailableTraffic()
            }
        } else {
            if (session.active) {
                endTrafficSession()
                session = VelumTrafficSession.snapshot()
            }
            durationView.text = "00:00"
            if (session.available) {
                updateTrafficLabels(session.reading, 0L, 0L)
            } else {
                showUnavailableTraffic()
            }
        }
    }

    private fun updateTrafficLabels(
        reading: VelumTrafficReading,
        downloadRate: Long,
        uploadRate: Long
    ) {
        rxSpeedView.text = formatRate(downloadRate)
        txSpeedView.text = formatRate(uploadRate)
        rxTotalView.text = VelumFormat.formatBytes(reading.rxTotalBytes)
        txTotalView.text = VelumFormat.formatBytes(reading.txTotalBytes)
        trafficGraph.addSample(downloadRate.toFloat(), uploadRate.toFloat())
    }

    private fun showUnavailableTraffic() {
        rxSpeedView.setText(R.string.value_none)
        txSpeedView.setText(R.string.value_none)
        rxTotalView.setText(R.string.value_none)
        txTotalView.setText(R.string.value_none)
        trafficGraph.addSample(0f, 0f)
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
        // TrafficStats.getRxBytes(String) baru tersedia mulai API 31. /proc/net/dev
        // menjaga kompatibilitas API 24-30; bila akses dibatasi, tampilkan nilai kosong.
        val line = File("/proc/net/dev").useLines { lines ->
            lines.firstOrNull { it.substringBefore(':').trim() == iface }
        } ?: return@runCatching -1L to -1L
        val values = line.substringAfter(':').trim().split(Regex("\\s+"))
        if (values.size < 16) -1L to -1L
        else values[0].toLong() to values[8].toLong()
    }.getOrDefault(-1L to -1L)

    private companion object {
        const val REQ_VPN = 1001
        const val DASHBOARD_REFRESH_MS = 1_000L
        const val POWER_GLYPH = "⏻"
    }
}
