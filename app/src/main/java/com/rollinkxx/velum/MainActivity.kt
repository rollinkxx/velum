package com.rollinkxx.velum

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.wireguard.android.backend.Tunnel

/**
 * Dashboard Velum dengan satu kontrol power untuk seluruh aksi koneksi.
 * Statistik berasal dari penghitung peer WireGuard; jika tidak tersedia,
 * UI menampilkan "—" dan tidak mengganti nilainya dengan perkiraan.
 */
class MainActivity : AppCompatActivity(), VelumController.Ui {

    private lateinit var statusView: TextView
    private lateinit var endpointView: TextView
    private lateinit var messageView: TextView
    private lateinit var statusDotView: TextView
    private lateinit var statusIconView: PremiumOrbView
    private lateinit var statePillView: TextView
    private lateinit var liveCardTitleView: TextView
    private lateinit var trafficView: PrismTrafficView
    private lateinit var actionButton: Button
    private lateinit var actionHintView: TextView
    private lateinit var resetView: TextView
    private lateinit var durationView: TextView
    private lateinit var ledgerShareView: TextView
    private lateinit var ledgerStatusView: TextView
    private lateinit var rxSpeedView: TextView
    private lateinit var txSpeedView: TextView
    private lateinit var rxPeakView: TextView
    private lateinit var txPeakView: TextView
    private lateinit var totalTransferView: TextView
    private var totalRxValueView: TextView? = null
    private var totalTxValueView: TextView? = null
    private lateinit var liveBadgeView: TextView
    private lateinit var liveBarDown: View
    private lateinit var liveBarUp: View
    private lateinit var themeChipView: TextView
    private lateinit var themeChipHitView: android.view.View
    private lateinit var rxLcdView: TextView
    private lateinit var txLcdView: TextView
    private lateinit var rxLadderView: LedLadderView
    private lateinit var txLadderView: LedLadderView
    private lateinit var peakLineView: TextView
    private lateinit var arusDownValueView: TextView
    private lateinit var arusUpValueView: TextView
    private lateinit var versionView: TextView
    private lateinit var deviceView: TextView
    private lateinit var controller: VelumController
    private lateinit var palette: ThemePalette

    private val mainHandler = Handler(Looper.getMainLooper())
    private val statsThread = HandlerThread("VelumTrafficStats").apply { start() }
    private val statsHandler = Handler(statsThread.looper)
    @Volatile private var dashboardActive = false
    @Volatile private var dashboardVisible = false
    private var suppressNextRateSample = false
    private var storageFailed = false

    /**
     * Pesan sah terakhir di baris pesan (hasil uji atau hint keadaan). Pesan kemajuan uji
     * tidak pernah menimpanya, sehingga baris itu dapat dipulihkan saat uji batal.
     */
    private var validMessage: CharSequence = ""

    private val dashboardTicker = object : Runnable {
        override fun run() {
            if (!dashboardActive) return
            // GoBackend.getStatistics() dapat melakukan I/O; jangan jalankan di main thread.
            val tunnelUp = VelumTunnel.state == Tunnel.State.UP
            val sessionActive = VelumTrafficSession.snapshot().active
            val stats = if (tunnelUp || sessionActive) {
                VelumTunnel.traffic(applicationContext)
            } else {
                null
            }
            mainHandler.post {
                if (dashboardActive && !isDestroyed) updateDashboard(stats, sampleArrived = true)
            }
            if (dashboardActive) {
                val delay = if (dashboardVisible) DASHBOARD_REFRESH_MS else BACKGROUND_REFRESH_MS
                statsHandler.postDelayed(this, delay)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Tema harus dipilih sebelum view di-inflate: warna, drawable, dan tipografi
        // seluruh layar datang dari style tema lewat atribut `velum*`.
        setTheme(ThemeController.styleRes(ThemeController.activeTheme(applicationContext)))
        super.onCreate(savedInstanceState)
        ThemeController.applySystemBars(this)
        setContentView(R.layout.activity_main)
        palette = ThemePalette.of(this)
        ThemeController.applyDashboard(findViewById(R.id.root), palette)
        VelumInsets.applySystemBars(findViewById(R.id.root))

        statusView = findViewById(R.id.status)
        endpointView = findViewById(R.id.endpoint)
        messageView = findViewById(R.id.message)
        validMessage = messageView.text
        statusDotView = findViewById(R.id.statusDot)
        statusIconView = findViewById(R.id.statusIcon)
        statePillView = findViewById(R.id.statePill)
        actionButton = findViewById(R.id.action)
        actionHintView = findViewById(R.id.actionHint)
        resetView = findViewById(R.id.reset)
        durationView = findViewById(R.id.duration)
        ledgerShareView = findViewById(R.id.ledgerShare)
        ledgerStatusView = findViewById(R.id.ledgerStatus)
        rxSpeedView = findViewById(R.id.rxSpeed)
        txSpeedView = findViewById(R.id.txSpeed)
        rxPeakView = findViewById(R.id.rxPeak)
        txPeakView = findViewById(R.id.txPeak)
        totalTransferView = findViewById(R.id.totalTransfer)
        totalRxValueView = findViewById(R.id.totalRxValue)
        totalTxValueView = findViewById(R.id.totalTxValue)
        liveBadgeView = findViewById(R.id.liveBadge)
        liveCardTitleView = findViewById(R.id.liveCardTitle)
        trafficView = findViewById(R.id.trafficGraph)
        liveBarDown = findViewById(R.id.liveBarDown)
        liveBarUp = findViewById(R.id.liveBarUp)
        versionView = findViewById(R.id.version)
        deviceView = findViewById(R.id.device)
        themeChipView = findViewById(R.id.themeChip)
        themeChipHitView = findViewById(R.id.themeChipHit)
        rxLcdView = findViewById(R.id.rxLcd)
        txLcdView = findViewById(R.id.txLcd)
        rxLadderView = findViewById(R.id.rxLadder)
        txLadderView = findViewById(R.id.txLadder)
        peakLineView = findViewById(R.id.peakLine)
        arusDownValueView = findViewById(R.id.arusDownValue)
        arusUpValueView = findViewById(R.id.arusUpValue)

        controller = try {
            VelumController(this, this)
        } catch (e: KeystoreUnavailableException) {
            // Tanpa keystore tidak ada tempat aman untuk kunci privat. Tampilkan
            // pemulihan (bukan crash) dan jangan biarkan lifecycle menyentuh controller.
            storageFailed = true
            VelumLog.w("Velum", "penyimpanan aman tidak tersedia saat start", e)
            showKeystoreFailure()
            return
        } catch (e: StorageException) {
            // Migrasi/IO lokal gagal: bukan alasan menyuruh pengguna mendaftar ulang.
            storageFailed = true
            VelumLog.w("Velum", "penyimpanan lokal bermasalah saat start", e)
            showStorageFailure()
            return
        }
        actionButton.setOnClickListener { onAction() }
        actionButton.setOnLongClickListener {
            confirmReset()
            true
        }
        resetView.setOnClickListener { confirmReset() }
        findViewById<View>(R.id.testAction)?.setOnClickListener {
            if (!storageFailed && ::controller.isInitialized) controller.runTest()
        }
        findViewById<View>(R.id.settingsAction)?.setOnClickListener { openSettings() }
        ThemeController.bindThemeChip(this, themeChipView, themeChipHitView)
        refreshStaticInfo()
        controller.applyCurrentState()
        restoreMessage()
    }

    override fun onStart() {
        super.onStart()
        if (storageFailed) return
        suppressNextRateSample = VelumTrafficSession.snapshot().active
        startDashboard()
    }

    override fun onResume() {
        super.onResume()
        if (storageFailed) return
        dashboardVisible = true
        suppressNextRateSample = VelumTrafficSession.snapshot().active
        controller.applyCurrentState()
        controller.refreshStateAsync { refreshStaticInfo() }
        startDashboard()
    }

    override fun onPause() {
        dashboardVisible = false
        super.onPause()
    }

    override fun onStop() {
        // Tidak ada alasan memanggil getStatistics() terus-menerus saat layar tidak
        // terlihat: total sesi hidup di level proses dan sampel pertama saat kembali
        // sudah ditekan (suppressNextRateSample).
        stopDashboard()
        super.onStop()
    }

    override fun onDestroy() {
        stopDashboard()
        statsThread.quitSafely()
        if (!storageFailed && ::controller.isInitialized) controller.destroy()
        super.onDestroy()
    }

    private fun startDashboard() {
        dashboardActive = true
        statsHandler.removeCallbacks(dashboardTicker)
        statsHandler.post(dashboardTicker)
    }

    private fun stopDashboard() {
        dashboardActive = false
        dashboardVisible = false
        statsHandler.removeCallbacks(dashboardTicker)
    }

    private fun showKeystoreFailure() {
        AlertDialog.Builder(this, ThemeController.dialogStyleRes(palette.theme))
            .setTitle(R.string.err_keystore_title)
            .setMessage(R.string.err_keystore_body)
            .setCancelable(false)
            .setPositiveButton(R.string.btn_close_app) { _, _ -> finish() }
            .show()
    }

    private fun showStorageFailure() {
        AlertDialog.Builder(this, ThemeController.dialogStyleRes(palette.theme))
            .setTitle(R.string.err_storage_title)
            .setMessage(R.string.err_storage)
            .setCancelable(false)
            .setPositiveButton(R.string.btn_close_app) { _, _ -> finish() }
            .show()
    }

    private fun confirmReset() {
        if (storageFailed || !::controller.isInitialized || controller.busy) return
        AlertDialog.Builder(this, ThemeController.dialogStyleRes(palette.theme))
            .setTitle(R.string.reset_confirm_title)
            .setMessage(R.string.reset_confirm_body)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_reset) { _, _ -> controller.factoryReset() }
            .show()
    }

    /** Pesan yang hilang setelah rotasi: `prevState` dimulai dari state sebenarnya. */
    private fun restoreMessage() {
        if (storageFailed || !::controller.isInitialized) return
        setValidMessage(
            if (controller.state == Tunnel.State.UP) {
                runCatching { Prefs.of(this).lastTest }.getOrNull()
                    ?.let { controller.testMessage(it) }
                    ?: getString(R.string.ui_hint_connected)
            } else {
                getString(R.string.ui_hint_off)
            }
        )
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun onAction() {
        VelumLog.d("Velum", "aksi: busy=${controller.busy} state=${controller.state}")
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
        // Diagnostik: tanpa baris ini, alur "dialog izin VPN" tidak meninggalkan jejak
        // apa pun dan tampak seperti sambungan yang menggantung.
        VelumLog.d("Velum", "izin VPN diminta lewat dialog sistem")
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
        applyStatusColor()
    }

    private fun applyStatusColor() {
        val color = palette.statusColor(
            controller.connectionState,
            controller.state == Tunnel.State.UP
        )
        statusView.setTextColor(palette.text)
        statusDotView.setTextColor(color)
    }

    override fun setMessageRes(resId: Int) {
        setValidMessage(getString(resId))
    }

    override fun setMessage(text: String) {
        setValidMessage(
            if (text.isEmpty() && controller.connectionState == ConnectionUiState.CONNECTING) {
                getString(R.string.ui_hint_connecting)
            } else {
                text
            }
        )
    }

    /**
     * Pesan kemajuan uji bersifat sementara: ia mengisi baris pesan tanpa menggantikan
     * [validMessage], sehingga baris itu bisa kembali ke hasil sah terakhir saat uji
     * selesai atau dibatalkan.
     */
    override fun setTestTextRes(resId: Int) {
        messageView.setText(resId)
    }

    override fun showTest(result: VelumTestResult?) {
        if (result != null) {
            setValidMessage(controller.testMessage(result))
        } else {
            // Uji batal/tunnel turun sebelum ada hasil: jangan tinggalkan pesan kemajuan.
            messageView.text = validMessage
        }
    }

    /** Menulis pesan sah (hasil uji/keadaan) dan menyimpannya sebagai acuan pemulihan. */
    private fun setValidMessage(text: CharSequence) {
        validMessage = text
        messageView.text = text
    }

    override fun render(state: Tunnel.State) {
        val up = state == Tunnel.State.UP
        val phase = controller.connectionState
        statusView.setText(
            when (phase) {
                ConnectionUiState.CONNECTING -> R.string.ui_status_connecting
                ConnectionUiState.DISCONNECTING -> R.string.ui_status_disconnecting
                ConnectionUiState.IDLE -> if (up) R.string.ui_status_connected else R.string.ui_status_off
            }
        )
        applyStatusColor()
        statusIconView.setState(phase, up)
        statusIconView.contentDescription = getString(
            when {
                up -> R.string.ui_status_connected
                phase == ConnectionUiState.CONNECTING -> R.string.ui_status_connecting
                else -> R.string.ui_status_off
            }
        )

        val pillText = when (phase) {
            ConnectionUiState.CONNECTING -> R.string.ui_pill_waiting
            ConnectionUiState.DISCONNECTING -> R.string.ui_pill_disconnecting
            ConnectionUiState.IDLE -> if (up) R.string.ui_pill_active else R.string.ui_pill_connect
        }
        statePillView.setText(pillText)
        statePillView.setTextColor(if (up && phase == ConnectionUiState.IDLE) palette.signal else palette.accent)
        statePillView.setBackgroundResource(
            if (up && phase == ConnectionUiState.IDLE) palette.pillGreen else palette.pillGold
        )

        actionButton.setBackgroundResource(palette.buttonBackground(phase, up))
        actionButton.setTextColor(palette.actionText(this, phase, up))
        actionButton.isEnabled = phase != ConnectionUiState.DISCONNECTING
        actionButton.text = when (phase) {
            ConnectionUiState.CONNECTING -> getString(R.string.ui_status_connecting)
            ConnectionUiState.DISCONNECTING -> getString(R.string.ui_status_disconnecting)
            ConnectionUiState.IDLE -> getString(if (up) R.string.btn_disconnect else R.string.btn_connect)
        }
        actionButton.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, null, null)
        actionButton.contentDescription = getString(
            when (phase) {
                ConnectionUiState.CONNECTING -> R.string.ui_power_cancel
                ConnectionUiState.DISCONNECTING -> R.string.ui_power_disconnecting
                ConnectionUiState.IDLE -> if (up) R.string.ui_power_disconnect else R.string.ui_power_connect
            }
        )
        actionHintView.setText(
            when (phase) {
                ConnectionUiState.CONNECTING -> R.string.btn_cancel
                ConnectionUiState.DISCONNECTING -> R.string.status_disconnecting
                ConnectionUiState.IDLE -> if (up) R.string.btn_disconnect else R.string.btn_connect
            }
        )
        trafficView.setActive(up && phase == ConnectionUiState.IDLE)
        if (phase == ConnectionUiState.CONNECTING && messageView.text.isBlank()) {
            setValidMessage(getString(R.string.ui_hint_connecting))
        }
        if (up && !VelumTrafficSession.snapshot().active) beginTrafficSession()
        refreshStaticInfo()
        updateDashboard()
    }

    override fun onConnectedVisual() {
        beginTrafficSession()
        trafficView.setActive(true)
        setValidMessage(getString(R.string.ui_hint_connected))
    }

    override fun onDisconnectedVisual() {
        trafficView.setActive(false)
        trafficView.clearSamples()
        setValidMessage(getString(R.string.ui_hint_off))
    }

    override fun onBeforeDisconnect() {
        // Dipanggil oleh VelumController pada worker sebelum GoBackend dimatikan.
        val session = VelumTrafficSession.snapshot()
        if (!session.active) return
        val stats = VelumTunnel.traffic(applicationContext)
        if (stats != null) {
            VelumTrafficSession.update(
                stats.rxBytes,
                stats.txBytes,
                SystemClock.elapsedRealtime(),
                suppressRate = true
            )
        }
    }

    override fun onAfterDisconnect(success: Boolean) {
        VelumTrafficSession.finishDisconnect(success)
    }

    override fun refreshStaticInfo() {
        val endpoint = runCatching { Prefs.of(this).effectiveEndpoint }.getOrNull()
        endpointView.text = if (controller.connectionState == ConnectionUiState.CONNECTING && controller.state != Tunnel.State.UP) {
            getString(R.string.ui_endpoint_searching)
        } else {
            endpoint ?: getString(R.string.ui_endpoint_none)
        }
        @Suppress("DEPRECATION")
        val packageInfo = packageManager.getPackageInfo(packageName, 0)
        versionView.text = getString(R.string.ui_version_value, packageInfo.versionName ?: "—")
        val maker = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val device = when {
            maker.isBlank() -> model
            model.isBlank() -> maker
            model.startsWith(maker, ignoreCase = true) -> model
            maker.startsWith(model, ignoreCase = true) -> maker
            else -> "$maker $model"
        }
        val androidVersion = Build.VERSION.RELEASE.orEmpty().trim()
        deviceView.text = when {
            device.isBlank() && androidVersion.isBlank() -> getString(R.string.ui_android)
            device.isBlank() -> getString(R.string.ui_android_version, androidVersion)
            androidVersion.isBlank() -> device
            else -> getString(R.string.ui_device_identity, device, androidVersion)
        }
    }

    private fun beginTrafficSession() {
        // Baseline akan diisi saat statistik pertama dari backend tersedia.
        if (!VelumTrafficSession.snapshot().active) {
            VelumTrafficSession.begin(-1L, -1L, SystemClock.elapsedRealtime())
        }
    }

    private fun endTrafficSession() {
        VelumTrafficSession.end()
    }

    private fun updateDashboard(
        stats: VelumTunnel.TrafficStats? = null,
        sampleArrived: Boolean = false
    ) {
        val session = VelumTrafficSession.snapshot()
        // Setelah intent Putuskan diterima, jangan pernah membuat sesi statistik
        // baru dari sampel ticker yang kebetulan selesai saat tunnel masih UP.
        if (controller.connectionState == ConnectionUiState.DISCONNECTING) {
            updateLiveBadge(isLive = false)
            if (session.available) {
                updateTrafficLabels(session.reading, 0L, 0L, recordSample = false)
            } else {
                showUnavailableTraffic()
            }
            return
        }

        val isUp = controller.state == Tunnel.State.UP
        var currentSession = session
        if (isUp) {
            if (!session.active) {
                beginTrafficSession()
                currentSession = VelumTrafficSession.snapshot()
            }
            if (sampleArrived) {
                if (stats != null) {
                    VelumTrafficSession.update(
                        stats.rxBytes,
                        stats.txBytes,
                        SystemClock.elapsedRealtime(),
                        suppressRate = suppressNextRateSample
                    )
                    suppressNextRateSample = false
                } else {
                    VelumTrafficSession.unavailable()
                }
            }
            currentSession = VelumTrafficSession.snapshot()
            updateLiveBadge(isLive = currentSession.available, waitingForStats = !currentSession.available)
            val now = SystemClock.elapsedRealtime()
            val startedAt = VelumTunnel.upSinceElapsedMs
            durationView.text = VelumFormat.formatDuration(
                if (startedAt > 0L) now - startedAt else 0L
            )
            if (currentSession.available) {
                updateTrafficLabels(
                    currentSession.reading,
                    currentSession.reading.rxBytesPerSecond,
                    currentSession.reading.txBytesPerSecond,
                    recordSample = true
                )
            } else {
                showUnavailableTraffic()
            }
        } else {
            updateLiveBadge(
                isLive = false,
                waitingForStats = controller.connectionState == ConnectionUiState.CONNECTING
            )
            if (currentSession.active && sampleArrived) {
                // Ambil delta terakhir jika backend masih mengembalikan statistik setelah DOWN.
                if (stats != null) {
                    VelumTrafficSession.update(
                        stats.rxBytes,
                        stats.txBytes,
                        SystemClock.elapsedRealtime(),
                        suppressRate = true
                    )
                }
                endTrafficSession()
                currentSession = VelumTrafficSession.snapshot()
            }
            durationView.setText(R.string.ui_duration_zero)
            ledgerStatusView.setText(R.string.ui_ledger_finished)
            if (currentSession.available) {
                updateTrafficLabels(currentSession.reading, 0L, 0L, recordSample = false)
            } else {
                showUnavailableTraffic()
            }
        }
    }

    private fun updateTrafficLabels(
        reading: VelumTrafficReading,
        downloadRate: Long,
        uploadRate: Long,
        recordSample: Boolean
    ) {
        rxSpeedView.text = formatRate(downloadRate)
        txSpeedView.text = formatRate(uploadRate)
        totalTransferView.text = VelumFormat.formatBytes(
            saturatingAdd(reading.rxTotalBytes, reading.txTotalBytes)
        )
        totalRxValueView?.text = VelumFormat.formatBytes(reading.rxTotalBytes)
        totalTxValueView?.text = VelumFormat.formatBytes(reading.txTotalBytes)
        val sessionTotal = saturatingAdd(reading.rxTotalBytes, reading.txTotalBytes)
        val downShare = if (sessionTotal > 0L) (reading.rxTotalBytes * 100L / sessionTotal).toInt() else 0
        val upShare = if (sessionTotal > 0L) 100 - downShare else 0
        ledgerShareView.text = getString(R.string.ui_ledger_share, downShare, upShare)
        ledgerStatusView.setText(
            if (VelumTrafficSession.snapshot().active) R.string.ui_ledger_active else R.string.ui_ledger_finished
        )
        // Tema Hardware Console 3D (varian C2): dua chip ARUS DATA + LCD + VU ladder.
        arusDownValueView.text = getString(R.string.ui_arus_value, downShare)
        arusUpValueView.text = getString(R.string.ui_arus_value, upShare)
        rxLcdView.text = formatRate(downloadRate)
        txLcdView.text = formatRate(uploadRate)
        rxLadderView.setRates(downloadRate, reading.peakRxBytesPerSecond)
        txLadderView.setRates(uploadRate, reading.peakTxBytesPerSecond)
        peakLineView.text = if (reading.peakRxBytesPerSecond > 0L || reading.peakTxBytesPerSecond > 0L) {
            getString(
                R.string.ui_peak_line_format,
                formatRate(reading.peakRxBytesPerSecond),
                formatRate(reading.peakTxBytesPerSecond)
            )
        } else {
            getString(R.string.ui_peak_line)
        }
        updateLiveBar(downloadRate, uploadRate)
        // Saat terputus, ticker tidak boleh mengisi grafik dengan sampel nol: keadaan
        // kosong "MENUNGGU TELEMETRI" harus tetap terlihat (FA-04).
        if (recordSample) trafficView.addSample(downloadRate, uploadRate)
        val stats = trafficView.stats()
        if (stats.sampleCount > 0) {
            rxPeakView.text = getString(R.string.ui_peak_value, formatRate(reading.peakRxBytesPerSecond))
            txPeakView.text = getString(R.string.ui_peak_value, formatRate(reading.peakTxBytesPerSecond))
        } else {
            rxPeakView.setText(R.string.ui_peak_placeholder)
            txPeakView.setText(R.string.ui_peak_placeholder)
        }
    }

    private fun updateLiveBadge(isLive: Boolean, waitingForStats: Boolean = false) {
        liveBadgeView.setText(R.string.ui_bullet)
        liveBadgeView.setTextColor(
            when {
                waitingForStats -> palette.warn
                isLive -> palette.signal
                else -> palette.muted
            }
        )
        liveCardTitleView.setText(
            when {
                waitingForStats -> R.string.ui_card_connecting
                isLive -> R.string.ui_live_telemetry
                else -> R.string.ui_card_idle
            }
        )
    }

    private fun updateLiveBar(downloadRate: Long, uploadRate: Long) {
        val down = downloadRate.coerceAtLeast(0L)
        val up = uploadRate.coerceAtLeast(0L)
        val total = saturatingAdd(down, up)
        val downWeight = if (total > 0L) down.toDouble() * 100.0 / total else 0.0
        val upWeight = if (total > 0L) up.toDouble() * 100.0 / total else 0.0
        (liveBarDown.layoutParams as LinearLayout.LayoutParams).weight = downWeight.toFloat()
        (liveBarUp.layoutParams as LinearLayout.LayoutParams).weight = upWeight.toFloat()
        liveBarDown.requestLayout()
    }

    private fun saturatingAdd(left: Long, right: Long): Long =
        if (Long.MAX_VALUE - left < right) Long.MAX_VALUE else left + right

    private fun showUnavailableTraffic() {
        rxSpeedView.setText(R.string.value_none)
        txSpeedView.setText(R.string.value_none)
        rxPeakView.setText(R.string.ui_peak_placeholder)
        txPeakView.setText(R.string.ui_peak_placeholder)
        totalTransferView.setText(R.string.value_none)
        totalRxValueView?.setText(R.string.value_none)
        totalTxValueView?.setText(R.string.value_none)
        ledgerShareView.setText(R.string.value_none)
        ledgerStatusView.setText(R.string.value_none)
        arusDownValueView.setText(R.string.value_none)
        arusUpValueView.setText(R.string.value_none)
        rxLcdView.setText(R.string.value_none)
        txLcdView.setText(R.string.value_none)
        rxLadderView.clear()
        txLadderView.clear()
        peakLineView.setText(R.string.ui_peak_line)
        (liveBarDown.layoutParams as LinearLayout.LayoutParams).weight = 0f
        (liveBarUp.layoutParams as LinearLayout.LayoutParams).weight = 0f
        liveBarDown.requestLayout()
    }

    private fun formatRate(bytesPerSecond: Long): String =
        VelumFormat.formatRate(bytesPerSecond)

    private companion object {
        const val REQ_VPN = 1001
        const val DASHBOARD_REFRESH_MS = 1_000L
        const val BACKGROUND_REFRESH_MS = 3_000L
    }
}
