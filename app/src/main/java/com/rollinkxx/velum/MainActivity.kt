package com.rollinkxx.velum

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.wireguard.android.backend.Tunnel
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Satu layar: merender status yang diputuskan [VelumController] dan mengurus hal yang
 * murni visual — tiker durasi, denyut titik status, notifikasi, dan laju trafik.
 *
 * Tidak ada lagi keputusan koneksi/uji di sini: semua ada di [VelumController] agar
 * tidak hilang saat Activity dibuat ulang dan bisa diuji secara terpisah.
 */
class MainActivity : AppCompatActivity(), VelumController.Ui {

    private lateinit var controller: VelumController
    private lateinit var statusView: TextView
    private lateinit var statusDot: View
    private lateinit var messageView: TextView
    private lateinit var toggleButton: Button
    private lateinit var testButton: Button
    // Baris aksi pada kartu: wadah LinearLayout yang bisa ditekan, bukan Button,
    // supaya ikon + judul + subjudul bisa disusun bebas.
    private lateinit var resetRow: View
    private lateinit var vpnSettingsRow: View
    private lateinit var copyDiagRow: View
    private lateinit var exclusionsRow: View
    private lateinit var endpointRow: View
    private lateinit var endpointSub: TextView
    /** Penyambungan ulang sesudah endpoint manual disimpan (pola layar pengecualian). */
    private val endpointWorker = Executors.newSingleThreadExecutor()
    private val updateWorker = Executors.newSingleThreadExecutor()
    private val downloadWorker = Executors.newSingleThreadExecutor()
    private val downloadCancel = AtomicBoolean(false)

    /** Menjaga agar dua onStart beruntun tidak mengantrekan dua cek rilis. */
    private val updateCheckInFlight = AtomicBoolean(false)
    private lateinit var updatePopup: UpdatePopupController
    private var updateDialog: UpdateDialog? = null
    private var appDialog: AlertDialog? = null
    private var createdFromState = false

    /**
     * Recreation (rotasi, tema, ukuran font) tidak boleh memicu permintaan jaringan,
     * tetapi instance hasil recreation tetap harus memeriksa saat dibuka lagi.
     * Flag ini dilepas sekali di onStart pertama setelah recreation.
     */
    private var skipNextUpdateCheck = false
    private var updateQueued = false
    private var downloadInProgress = false
    private var pendingInstallFile: File? = null
    private var awaitingInstallPermission = false
    private var installerLaunched = false
    private var permissionDialogOpen = false
    private var updateDelayElapsed = false
    private lateinit var infoDuration: TextView
    private lateinit var infoEndpoint: TextView
    private lateinit var infoTest: TextView
    private lateinit var infoData: TextView
    private lateinit var vpnSettingsSub: TextView

    private val showUpdateRunnable = Runnable {
        updateDelayElapsed = true
        maybeShowUpdate()
    }

    private val main = Handler(Looper.getMainLooper())

    /** Persetujuan VPN sistem; hasilnya diteruskan ke controller. */
    private val vpnLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        permissionDialogOpen = false
        if (result.resultCode == Activity.RESULT_OK) controller.connect() else setMessageRes(R.string.err_vpn_denied)
        maybeShowUpdate()
    }

    /** Izin notifikasi Android 13+; hasilnya tidak kritis — aplikasi tetap jalan. */
    private val notifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        permissionDialogOpen = false
        maybeShowUpdate()
    }

    /** Apakah UI sedang terlihat; tiker & denyut hanya hidup bila true (hemat baterai). */
    private var visible = false
    private var pulse: ValueAnimator? = null
    /** Pelacak laju trafik (jendela geser 5 dtk); satu per sesi tunnel. */
    private val rate = VelumRate.Tracker()
    private var lastRxBytes = -1L
    private var lastTxBytes = -1L
    /** Kapan terakhir penghitung trafik berubah (elapsedRealtime); untuk deteksi basi. */
    private var lastTrafficMs = 0L
    private var staleWarned = false

    private val ticker = object : Runnable {
        override fun run() {
            setTextIfChanged(infoDuration, VelumFormat.formatDuration(connectedMs()))
            pollStats()
            main.postDelayed(this, 1000)
        }
    }

    /**
     * Durasi koneksi, dibaca dari [VelumTunnel] — bukan dari jam milik Activity.
     *
     * Sebelumnya layar menyimpan `connectedSinceMs` sendiri dan mengisinya ulang setiap
     * kali status diterapkan, sehingga rotasi layar (yang membuat ulang Activity)
     * mengembalikan durasi ke `00:00` padahal koneksi tidak pernah putus.
     */
    private fun connectedMs(): Long {
        val since = VelumTunnel.upSinceElapsedMs
        return if (since <= 0L) 0L else SystemClock.elapsedRealtime() - since
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        // Wajib sejak targetSdk 36: jendela menggambar sampai ke tepi layar.
        VelumInsets.applySystemBars(findViewById(R.id.root))

        statusView = findViewById(R.id.status)
        statusDot = findViewById(R.id.statusDot)
        messageView = findViewById(R.id.message)
        toggleButton = findViewById(R.id.toggle)
        testButton = findViewById(R.id.test)
        resetRow = findViewById(R.id.reset)
        vpnSettingsRow = findViewById(R.id.vpnSettings)
        copyDiagRow = findViewById(R.id.copyDiag)
        exclusionsRow = findViewById(R.id.exclusions)
        endpointRow = findViewById(R.id.endpointManual)
        endpointSub = findViewById(R.id.subEndpointManual)
        infoDuration = findViewById(R.id.infoDuration)
        infoEndpoint = findViewById(R.id.infoEndpoint)
        infoTest = findViewById(R.id.infoTest)
        infoData = findViewById(R.id.infoData)
        vpnSettingsSub = findViewById(R.id.subVpnSettings)
        createdFromState = savedInstanceState != null
        skipNextUpdateCheck = createdFromState
        updatePopup = UpdatePopupController(appUpdateSession)
        if (!createdFromState) cleanupStaleUpdateFiles()

        // Controller membuka penyimpanan terenkripsi lewat Prefs.of: bila keystore
        // perangkat gagal, tidak ada tempat aman untuk kunci privat dan aplikasi tidak
        // boleh berpura-pura bisa dipakai. Dialog modal menjelaskannya, lalu aplikasi
        // ditutup — tanpa listener apa pun terpasang, jadi tidak ada interaksi yang
        // bisa menyentuh controller yang tidak pernah jadi.
        controller = try {
            VelumController(this, this)
        } catch (e: KeystoreUnavailableException) {
            showKeystoreUnavailableDialog()
            return
        }

        toggleButton.setOnClickListener { onToggle() }
        testButton.setOnClickListener { controller.runTest() }
        resetRow.setOnClickListener { onReset() }
        vpnSettingsRow.setOnClickListener { onOpenVpnSettings() }
        copyDiagRow.setOnClickListener { copyDiagnostics() }
        exclusionsRow.setOnClickListener { onOpenExclusions() }
        endpointRow.setOnClickListener { showEndpointDialog() }

        refreshStaticInfo()
        loadCachedUpdate()
        requestNotificationPermissionIfNeeded()
    }

    /**
     * Keystore perangkat gagal dibuka: kunci privat tidak bisa disimpan terenkripsi.
     * Non-modal dibatalkan (setCancelable(false)) karena TIDAK ada jalan memakai
     * aplikasi tanpa penyimpanan aman — satu-satunya aksi adalah menutup aplikasi,
     * dan setelah keystore pulih (umumnya dengan menyalakan ulang perangkat) pengguna
     * kembali dan mendaftar ulang.
     */
    private fun showKeystoreUnavailableDialog() {
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.err_keystore_title)
            .setMessage(R.string.err_keystore_body)
            .setCancelable(false)
            .setPositiveButton(R.string.btn_close_app) { _, _ -> finish() }
            .create()
        showTrackedDialog(dialog)
    }

    /** Dialog aplikasi lain ikut diantrekan sebelum popup update muncul. */
    private fun showTrackedDialog(dialog: AlertDialog) {
        appDialog = dialog
        dialog.setOnDismissListener {
            appDialog = null
            maybeShowUpdate()
        }
        dialog.show()
    }


    override fun onStart() {
        super.onStart()
        // Bila inisialisasi gagal karena keystore (dialog wajib sedang tampil), tidak ada
        // controller untuk dikontak — menunggu pengguna menutup aplikasi dari dialog.
        if (!::controller.isInitialized) return
        visible = true
        updatePopup.onForegroundStart(createdFromState)
        updatePopup.onTunnelState(controller.state, controller.connectionState)
        updateDelayElapsed = false
        controller.applyCurrentState()
        main.removeCallbacks(showUpdateRunnable)
        main.postDelayed(showUpdateRunnable, UPDATE_POPUP_DELAY_MS)
        // Cek pembaruan setiap aplikasi dibuka, bukan hanya saat proses dibuat.
        // Recreation melepas flag sekali agar instance hasil rotasi tidak memicu
        // permintaan, tetapi pembukaan berikutnya tetap memeriksa.
        if (skipNextUpdateCheck) skipNextUpdateCheck = false else checkForUpdates()
        // Pulihkan tiker & denyut bila tunnel masih UP dari sesi sebelumnya.
        startTicker()
        if (controller.state == Tunnel.State.UP) {
            startPulse()
            // Layar ini bisa jadi hasil rotasi atau kembali dari latar, dan pada kedua
            // kasus itu `onConnectedVisual()` TIDAK dipanggil (tidak ada transisi).
            resetTrafficBaseline()
        }
        refreshAlwaysOn()
        controller.refreshStateAsync { controller.resumeIfNeeded() }
    }

    /**
     * Tiker durasi + pemantau trafik dimatikan selama UI tak terlihat. Proses aplikasi
     * ditahan hidup oleh VpnService library selama tunnel UP, jadi tanpa ini tiker 1 Hz
     * akan terus membangunkan CPU di latar belakang. Durasi tetap benar saat tiker
     * dinyalakan lagi karena dihitung dari [VelumTunnel.upSinceElapsedMs], bukan dari
     * jam milik Activity.
     */
    override fun onStop() {
        visible = false
        main.removeCallbacks(showUpdateRunnable)
        updatePopup.onForegroundStop(isChangingConfigurations)
        if (!isChangingConfigurations) {
            if (downloadInProgress) {
                downloadCancel.set(true)
                downloadInProgress = false
            }
            updateDialog?.dismiss()
            updateDialog = null
            updatePopup.setDialogOpen(false)
        }
        stopTicker()
        stopPulse() // animasi per-frame tak perlu berjalan saat UI tak terlihat
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        resumePendingInstall()
    }

    override fun onDestroy() {
        if (::controller.isInitialized) controller.destroy()
        downloadCancel.set(true)
        downloadWorker.shutdownNow()
        // Rotasi membawa Activity ini ke onDestroy; APK yang sudah terunduh harus
        // bertahan agar pengguna tidak mengunduh ulang.
        if (!isChangingConfigurations && !installerLaunched && !awaitingInstallPermission) {
            pendingInstallFile?.delete()
            pendingInstallFile = null
        }
        updateDialog?.dismiss()
        updateDialog = null
        // shutdown(), BUKAN shutdownNow(): memotong restart() di tengah berarti
        // membiarkan tunnel turun padahal pengguna tidak pernah memintanya.
        endpointWorker.shutdown()
        // shutdown(), bukan shutdownNow(): biarkan pemeriksaan yang sudah berjalan
        // menyimpan hasil/timestamp agar Activity baru tidak kehilangan data.
        updateWorker.shutdown()
        main.removeCallbacks(showUpdateRunnable)
        stopTicker()
        pulse?.cancel()
        super.onDestroy()
    }

    // ---------- Aksi yang masih milik UI ----------

    private fun onToggle() {
        when (controller.connectionState) {
            ConnectionUiState.CONNECTING -> {
                controller.cancelConnect()
                return
            }
            ConnectionUiState.DISCONNECTING -> return
            ConnectionUiState.IDLE -> Unit
        }
        if (controller.state == Tunnel.State.UP) {
            controller.disconnect()
            return
        }
        val intent = controller.vpnIntent()
        if (intent != null) {
            permissionDialogOpen = true
            vpnLauncher.launch(intent)
        } else {
            controller.connect()
        }
    }

    /** Daftar ulang menghapus registrasi: minta konfirmasi dulu. */
    private fun onReset() {
        if (controller.busy || updateDialog?.isShowing() == true) return
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.reset_confirm_title)
            .setMessage(R.string.reset_confirm_body)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_reset) { _, _ -> controller.reset() }
            .create()
        showTrackedDialog(dialog)
    }

    /**
     * Cek rilis GitHub di latar. Jeda otomatis 6 jam ([UpdateChecker.shouldCheck]),
     * diperpanjang bertahap sampai 24 jam setelah kegagalan berturut-turut. Hasil
     * disimpan di prefs; popup memakai cache itu sehingga rotasi tidak memicu
     * request atau popup baru.
     */
    private fun checkForUpdates() {
        if (!updateCheckInFlight.compareAndSet(false, true)) return
        try {
            checkForUpdatesTerjadwal()
        } finally {
            updateCheckInFlight.set(false)
        }
    }

    private fun checkForUpdatesTerjadwal() {
        val prefs = Prefs.of(this)
        val startedAt = System.currentTimeMillis()
        if (!UpdateChecker.shouldCheck(
                prefs.lastUpdateCheckMs,
                startedAt,
                false,
                prefs.updateFailStreak
            )
        ) {
            return
        }
        // Waktu percobaan ditulis sebelum dispatch supaya dua onStart beruntun tidak
        // mengantrekan dua permintaan ke worker.
        prefs.lastUpdateCheckMs = startedAt
        runCatching {
            updateWorker.execute {
                val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
                val result = UpdateChecker.check(BuildConfig.VERSION_NAME, abi)
                when (result) {
                    is UpdateResult.Available, UpdateResult.UpToDate -> prefs.updateFailStreak = 0
                    UpdateResult.Unavailable ->
                        prefs.updateFailStreak = (prefs.updateFailStreak + 1).coerceAtMost(5)
                }
                persistUpdateResult(prefs, result)
                main.post {
                    if (isFinishing || isDestroyed) return@post
                    when (result) {
                        is UpdateResult.Available -> {
                            updatePopup.setAvailable(result)
                            maybeShowUpdate()
                        }
                        UpdateResult.UpToDate -> updatePopup.setAvailable(null)
                        UpdateResult.Unavailable -> Unit
                    }
                }
            }
        }
    }

    private fun loadCachedUpdate() {
        val prefs = Prefs.of(this)
        val version = prefs.updateAvailableVersion ?: return
        if (!UpdateChecker.isNewer(BuildConfig.VERSION_NAME, version)) {
            clearCachedUpdate(prefs)
            return
        }
        val name = prefs.updateApkName
        val apkUrl = prefs.updateApkUrl
        val checksumUrl = prefs.updateChecksumUrl
        if (name.isNullOrEmpty() || apkUrl == null || checksumUrl == null ||
            !apkUrl.startsWith("https://") || !checksumUrl.startsWith("https://")
        ) {
            clearCachedUpdate(prefs)
            return
        }
        updatePopup.setAvailable(
            UpdateResult.Available(
                version = version,
                apkName = name,
                apkUrl = apkUrl,
                checksumUrl = checksumUrl,
                apkSizeBytes = prefs.updateApkSize.takeIf { it > 0L },
                changelog = prefs.updateChangelog.orEmpty()
            )
        )
    }

    private fun persistUpdateResult(prefs: Prefs, result: UpdateResult) {
        when (result) {
            is UpdateResult.Available -> {
                prefs.updateAvailableVersion = result.version
                prefs.updateApkName = result.apkName
                prefs.updateApkUrl = result.apkUrl
                prefs.updateChecksumUrl = result.checksumUrl
                prefs.updateApkSize = result.apkSizeBytes ?: -1L
                prefs.updateChangelog = result.changelog
            }
            UpdateResult.UpToDate -> clearCachedUpdate(prefs)
            UpdateResult.Unavailable -> Unit
        }
    }

    private fun clearCachedUpdate(prefs: Prefs) {
        prefs.updateAvailableVersion = null
        prefs.updateApkName = null
        prefs.updateApkUrl = null
        prefs.updateChecksumUrl = null
        prefs.updateApkSize = -1L
        prefs.updateChangelog = null
    }

    private fun maybeShowUpdate() {
        if (!::controller.isInitialized || !::updatePopup.isInitialized) return
        if (!visible || isFinishing || isDestroyed || !updateDelayElapsed) return
        if (permissionDialogOpen || appDialog?.isShowing == true) {
            updateQueued = true
            return
        }
        if (updateDialog?.isShowing() == true) return
        if (!updatePopup.canShow()) return
        val release = updatePopup.available ?: return
        val dialog = UpdateDialog(this, release, object : UpdateDialog.Listener {
            override fun onDownload() {
                if (downloadInProgress) cancelDownload() else startDownload(release)
            }

            override fun onLater() {
                if (downloadInProgress) {
                    downloadCancel.set(true)
                    downloadInProgress = false
                }
                if (!installerLaunched) pendingInstallFile?.let(::cleanupUpdateFile)
                updatePopup.markLater()
                updateDialog?.dismiss()
            }
        })
        updateDialog = dialog
        updatePopup.setDialogOpen(true)
        updatePopup.markShown()
        dialog.setOnDismissListener {
            updateDialog = null
            updatePopup.setDialogOpen(false)
            if (updateQueued) {
                updateQueued = false
                maybeShowUpdate()
            }
        }
        dialog.show()
        updateQueued = false
    }

    private fun startDownload(release: UpdateResult.Available) {
        if (downloadInProgress) return
        val safeName = File(release.apkName).name
        if (safeName.isEmpty() || safeName != release.apkName) {
            updateDialog?.setFailed(getString(R.string.update_file_failed))
            return
        }
        val target = File(updateDir(), safeName)
        target.delete()
        downloadCancel.set(false)
        downloadInProgress = true
        updateDialog?.setDownloading()
        runCatching {
            downloadWorker.execute {
                val state = UpdateDownloader().download(
                    apkUrl = release.apkUrl,
                    checksumUrl = release.checksumUrl,
                    target = target,
                    onState = { value ->
                        main.post {
                            if (!isFinishing && !isDestroyed) {
                                when (value) {
                                    is UpdateDownloadState.Running ->
                                        updateDialog?.setProgress(value.bytes, value.total)
                                    UpdateDownloadState.Verifying -> updateDialog?.setVerifying()
                                    else -> Unit
                                }
                            }
                        }
                    },
                    isCancelled = { downloadCancel.get() }
                )
                main.post {
                    if (!isFinishing && !isDestroyed) handleDownloadFinished(state)
                }
            }
        }.onFailure {
            downloadInProgress = false
            target.delete()
            updateDialog?.setFailed(getString(R.string.update_network_failed))
        }
    }

    private fun cancelDownload() {
        downloadCancel.set(true)
        updateDialog?.setVerifying()
    }

    private fun handleDownloadFinished(state: UpdateDownloadState) {
        downloadInProgress = false
        if (!visible) {
            (state as? UpdateDownloadState.Ready)?.file?.delete()
            return
        }
        if (downloadCancel.get()) {
            (state as? UpdateDownloadState.Ready)?.file?.delete()
            if (state is UpdateDownloadState.Cancelled) updateDialog?.setCancelled()
            return
        }
        when (state) {
            is UpdateDownloadState.Ready -> installOrRequestPermission(state.file)
            is UpdateDownloadState.Failed -> updateDialog?.setFailed(downloadErrorText(state.error))
            UpdateDownloadState.Cancelled -> updateDialog?.setCancelled()
            else -> Unit
        }
    }

    private fun downloadErrorText(error: UpdateDownloadError): String = getString(
        when (error) {
            UpdateDownloadError.CHECKSUM_MISSING -> R.string.update_checksum_missing
            UpdateDownloadError.CHECKSUM_MISMATCH -> R.string.update_checksum_mismatch
            UpdateDownloadError.NETWORK -> R.string.update_network_failed
            UpdateDownloadError.FILE -> R.string.update_file_failed
        }
    )

    private fun installOrRequestPermission(file: File) {
        pendingInstallFile = file
        if (canInstallPackages()) {
            updateDialog?.setStatus(getString(R.string.update_install_opening))
            installerLaunched = true
            launchInstaller(file)
            return
        }
        awaitingInstallPermission = true
        updateDialog?.setStatus(getString(R.string.update_install_settings))
        Toast.makeText(this, R.string.update_install_permission, Toast.LENGTH_LONG).show()
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:$packageName")
        )
        runCatching { startActivity(intent) }.onFailure {
            awaitingInstallPermission = false
            cleanupUpdateFile(file)
            updateDialog?.setFailed(getString(R.string.update_install_failed))
        }
    }

    private fun resumePendingInstall() {
        val file = pendingInstallFile ?: return
        if (installerLaunched) {
            cleanupUpdateFile(file)
            return
        }
        if (awaitingInstallPermission) {
            if (canInstallPackages()) {
                awaitingInstallPermission = false
                installerLaunched = true
                launchInstaller(file)
            } else {
                updateDialog?.setStatus(getString(R.string.update_install_permission))
            }
        }
    }

    private fun launchInstaller(file: File) {
        val verification = verifyUpdateApk(file)
        if (verification != UpdateApkVerification.Valid) {
            cleanupUpdateFile(file)
            updateDialog?.setFailed(getString(updateApkErrorText(verification)))
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(
                this,
                "$packageName.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(intent)
            updateDialog?.dismiss()
        }.onFailure {
            installerLaunched = false
            cleanupUpdateFile(file)
            updateDialog?.setFailed(getString(R.string.update_install_failed))
        }
    }

    private fun updateApkErrorText(result: UpdateApkVerification): Int = when (result) {
        UpdateApkVerification.Valid -> R.string.update_install_opening
        UpdateApkVerification.Unreadable -> R.string.update_apk_invalid
        UpdateApkVerification.WrongPackage -> R.string.update_apk_package
        UpdateApkVerification.NotNewer -> R.string.update_apk_not_newer
        UpdateApkVerification.SignerMismatch -> R.string.update_apk_signer
    }

    /**
     * Membaca metadata APK dari file dan membandingkannya dengan aplikasi terpasang.
     * API 28+ memakai signing certificate; API 24-27 memakai signatures lama.
     */
    private fun verifyUpdateApk(file: File): UpdateApkVerification {
        return try {
            val flags = if (Build.VERSION.SDK_INT >= 28) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            val archive = packageManager.getPackageArchiveInfo(file.absolutePath, flags)
                ?: return UpdateApkVerification.Unreadable
            val installed = packageManager.getPackageInfo(packageName, flags)
            val archiveVersion = if (Build.VERSION.SDK_INT >= 28) {
                archive.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                archive.versionCode.toLong()
            }
            UpdateApkVerifier.verify(
                archive = ApkIdentity(
                    packageName = archive.packageName.orEmpty(),
                    versionCode = archiveVersion,
                    signerSha256 = signerSha256(archive)
                ),
                expectedPackage = BuildConfig.APPLICATION_ID,
                currentVersionCode = BuildConfig.VERSION_CODE.toLong(),
                installedSignerSha256 = signerSha256(installed)
            )
        } catch (e: Exception) {
            VelumLog.w("Velum", "verifikasi APK tidak terbaca", e)
            UpdateApkVerification.Unreadable
        }
    }

    @Suppress("DEPRECATION")
    private fun signerSha256(info: PackageInfo): Set<String> {
        val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners
        } else {
            info.signatures
        }
        return signatures.orEmpty().mapNotNull { signature ->
            runCatching {
                MessageDigest.getInstance("SHA-256")
                    .digest(signature.toByteArray())
                    .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            }.getOrNull()
        }.toSet()
    }

    private fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < 26 || packageManager.canRequestPackageInstalls()

    private fun cleanupUpdateFile(file: File) {
        file.delete()
        if (pendingInstallFile == file) pendingInstallFile = null
        installerLaunched = false
        awaitingInstallPermission = false
    }

    private fun updateDir(): File = File(cacheDir, "updates").apply { mkdirs() }

    private fun cleanupStaleUpdateFiles() {
        updateDir().listFiles()?.forEach { it.delete() }
    }

    /**
     * Android 13+: minta izin notifikasi hanya bila belum diberikan; versi lama
     * auto-granted. Menghindari permintaan berulang setiap kali layar dibuat.
     */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < 33) return
        val granted = checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            permissionDialogOpen = true
            notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** Membuka layar pemilihan aplikasi yang dikecualikan dari tunnel. */
    private fun onOpenExclusions() {
        startActivity(Intent(this, AppExclusionActivity::class.java))
    }

    /**
     * Dialog endpoint manual: memaksa satu `host:port` dan melewati proba otomatis.
     *
     * Validasi ([VelumFormat.normalizeManualEndpoint], murni/teruji unit) terjadi saat
     * Simpan — tombolnya dipasang sesudah `show()` supaya masukan yang salah memberi
     * kesalahan pada kolom TANPA menutup dialog. Mengosongkan kolom (atau tombol Hapus)
     * menghapus pilihan manual dan mengembalikan pemilihan otomatis.
     */
    private fun showEndpointDialog() {
        if (updateDialog?.isShowing() == true) return
        val prefs = Prefs.of(this)
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            hint = getString(R.string.endpoint_hint)
            setText(prefs.manualEndpoint.orEmpty())
            setSingleLine()
        }
        val density = resources.displayMetrics.density
        val wadah = FrameLayout(this).apply {
            setPadding((20 * density).toInt(), (10 * density).toInt(), (20 * density).toInt(), 0)
            addView(input)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.endpoint_dialog_title)
            .setMessage(R.string.endpoint_dialog_body)
            .setView(wadah)
            .setNegativeButton(R.string.btn_cancel, null)
            .setNeutralButton(R.string.endpoint_clear) { _, _ -> applyManualEndpoint(null) }
            .setPositiveButton(R.string.btn_save, null)
            .create()
        showTrackedDialog(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val raw = input.text.toString().trim()
            if (raw.isEmpty()) {
                applyManualEndpoint(null)
                dialog.dismiss()
                return@setOnClickListener
            }
            val ternormalisasi = VelumFormat.normalizeManualEndpoint(raw)
            if (ternormalisasi == null) {
                input.error = getString(R.string.endpoint_invalid)
            } else {
                applyManualEndpoint(ternormalisasi)
                dialog.dismiss()
            }
        }
    }

    /**
     * Menerapkan endpoint manual dan memperbarui tampilan.
     *
     * Nilai hanya dibaca saat tunnel dibangun, jadi perubahan berlaku pada penyambungan
     * berikutnya — KECUALI tunnel sedang naik: di sana penyambungan ulang dilakukan
     * lewat [VelumTunnel.restart] (atomik terhadap pelaku lain, membaca ulang niat
     * pengguna di tengah jalan), pola yang sama dengan penyimpanan pengecualian aplikasi.
     */
    private fun applyManualEndpoint(value: String?) {
        val prefs = Prefs.of(this)
        if (prefs.manualEndpoint == value) {
            Toast.makeText(
                this,
                if (value == null) R.string.endpoint_cleared else R.string.endpoint_saved,
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val oldManual = prefs.manualEndpoint
        prefs.manualEndpoint = value
        val nextWorking = VelumProbePolicy.workingEndpointAfterManualChange(
            oldManual = oldManual,
            workingEndpoint = prefs.workingEndpoint
        )
        if (prefs.workingEndpoint != nextWorking) prefs.workingEndpoint = nextWorking
        refreshStaticInfo()
        if (controller.state == Tunnel.State.UP) {
            Toast.makeText(this, R.string.endpoint_saved_restarting, Toast.LENGTH_SHORT).show()
            endpointWorker.execute {
                try {
                    if (!VelumConnectionContract.reconnect(
                            applicationContext,
                            prefs,
                            VelumConnectionContract.HANDSHAKE_WAIT_MS
                        ) { !prefs.wasUp }
                    ) {
                        VelumLog.w(TAG, "endpoint manual tidak menghasilkan handshake")
                    }
                } catch (e: Exception) {
                    VelumLog.w(TAG, "gagal menyambungkan ulang setelah endpoint manual disimpan", e)
                }
            }
        } else {
            Toast.makeText(
                this,
                if (value == null) R.string.endpoint_cleared else R.string.endpoint_saved,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /**
     * Salin ringkasan keadaan ke clipboard untuk dilampirkan ke laporan gangguan.
     * Isinya sengaja ramah privasi: tanpa kunci privat, identitas perangkat, atau
     * alamat IP (lihat `VelumDiagnostics`).
     */
    private fun copyDiagnostics() {
        controller.runStats { stats ->
            val up = controller.state == Tunnel.State.UP
            val snapshot = VelumDiagnostics.Snapshot(
                appVersion = appVersionName(),
                state = getString(if (up) R.string.status_connected else R.string.status_disconnected),
                endpoint = Prefs.of(this).effectiveEndpoint,
                handshakeAgeSec = stats?.latestHandshakeMs
                    ?.takeIf { it > 0L }
                    ?.let { (System.currentTimeMillis() - it) / 1000 },
                rxBytes = stats?.rxBytes ?: 0L,
                txBytes = stats?.txBytes ?: 0L,
                connectedSec = if (up) connectedMs() / 1000 else 0L,
                excludedApps = Prefs.of(this).excludedApps.toList(),
                // Ikut disertakan: tanpa ini laporan gangguan dari perangkat hanya memuat
                // keadaan saat itu, bukan alasan uji terakhir gagal.
                lastTest = renderTest(Prefs.of(this).lastTest),
                // Keadaan internal — ditambahkan 2026-09-13 atas persetujuan maintainer
                // karena pengujian dilakukan di perangkat TANPA adb. Baris-baris ini yang
                // mengubah uji konkurensi dan daya tahan proses dari "tidak bisa diperiksa"
                // menjadi "cukup dilihat". `Process.getStartElapsedRealtime()` ada sejak
                // API 24 (minSdk repo ini 24), jadi tanpa guard versi.
                wasUp = Prefs.of(this).wasUp,
                intentGen = VelumTunnel.currentIntent,
                monitorActive = ReconnectMonitor.isActive,
                processAgeSec = (SystemClock.elapsedRealtime() -
                    android.os.Process.getStartElapsedRealtime()) / 1000,
                boot = VelumDiagnostics.decodeBoot(Prefs.of(this).bootRecord),
                recentEvents = VelumLog.recent(20),
                nowEpochMs = System.currentTimeMillis()
            )
            val clipboard = getSystemService(android.content.ClipboardManager::class.java)
            clipboard?.setPrimaryClip(
                android.content.ClipData.newPlainText("diagnostik velum", VelumDiagnostics.render(snapshot))
            )
            Toast.makeText(this, R.string.diag_copied, Toast.LENGTH_SHORT).show()
        }
    }

    @Suppress("DEPRECATION")
    private fun appVersionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        VelumLog.d("Velum", "versionName tidak terbaca", e)
        "?"
    }

    /** Membuka pengaturan VPN sistem (always-on & blokir tanpa VPN dikelola Android). */
    private fun onOpenVpnSettings() {
        try {
            startActivity(Intent("android.settings.VPN_SETTINGS"))
        } catch (e: Exception) {
            setMessageRes(R.string.err_no_settings)
        }
    }

    /**
     * Menampilkan keadaan "Selalu aktif" sistem pada subjudul baris aksi.
     *
     * Pembacaan hanya berhasil saat tunnel UP (VpnService hidup di proses ini) dan
     * Android 29+; selain itu subjudul kembali ke teks netral "Pengaturan VPN sistem"
     * — kita tidak menebak keadaan yang tidak bisa dibaca (§11).
     */
    private fun refreshAlwaysOn() {
        if (controller.state != Tunnel.State.UP) {
            vpnSettingsSub.setText(R.string.sub_vpn_settings)
            return
        }
        controller.runAlwaysOnState { s ->
            vpnSettingsSub.setText(
                when {
                    s == null -> R.string.sub_vpn_settings
                    s.alwaysOn && s.lockdown -> R.string.sub_vpn_settings_on_lockdown
                    s.alwaysOn -> R.string.sub_vpn_settings_on
                    else -> R.string.sub_vpn_settings_off
                }
            )
        }
    }

    // ---------- Implementasi VelumController.Ui ----------

    override fun setBusy(state: ConnectionUiState) {
        val busy = state != ConnectionUiState.IDLE
        // CONNECTING sengaja tetap aktif: tombol berubah menjadi "Batal" agar
        // pengguna bisa membatalkan handshake yang sedang berjalan. DISCONNECTING
        // tidak boleh dibatalkan dengan tombol yang sama.
        toggleButton.isEnabled = state != ConnectionUiState.DISCONNECTING
        when (state) {
            ConnectionUiState.CONNECTING -> toggleButton.setText(R.string.btn_cancel)
            ConnectionUiState.DISCONNECTING -> toggleButton.setText(R.string.status_disconnecting)
            ConnectionUiState.IDLE -> toggleButton.setText(
                if (controller.state == Tunnel.State.UP) R.string.btn_disconnect else R.string.btn_connect
            )
        }
        resetRow.isEnabled = !busy
        // LinearLayout tak punya status visual seperti Button, jadi keadaan
        // nonaktif ditandai dengan peredupan agar tetap terlihat jelas.
        resetRow.alpha = if (busy) 0.45f else 1f
        testButton.isEnabled = !busy
        if (::updatePopup.isInitialized) {
            updatePopup.onTunnelState(controller.state, state)
            if (state != ConnectionUiState.IDLE) {
                updateDialog?.dismiss()
            } else {
                maybeShowUpdate()
            }
        }
    }

    override fun setStatusText(resId: Int) {
        statusView.setText(resId)
    }

    override fun setMessageRes(resId: Int) {
        renderMessage(getString(resId))
    }

    override fun setMessage(text: String) {
        renderMessage(text)
    }

    /** Subtitle hanya mengambil ruang saat benar-benar memiliki pesan untuk ditampilkan. */
    private fun renderMessage(text: CharSequence?) {
        messageView.text = text ?: ""
        messageView.visibility = if (messageView.text.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    /**
     * Teks sementara selama uji berjalan ("Menunggu data…", "Menguji…", "Mencari endpoint…").
     * Hasil akhirnya selalu lewat [showTest] supaya hanya ada satu jalur penerjemahan.
     */
    override fun setTestTextRes(resId: Int) {
        infoTest.setText(resId)
    }

    /** Menampilkan hasil uji terakhir; `null` berarti belum pernah diuji. */
    override fun showTest(result: VelumTestResult?) {
        infoTest.text = renderTest(result)
    }

    /**
     * Satu-satunya tempat [VelumTestResult] menjadi teks. Dipakai saat uji selesai **dan**
     * saat layar dibuat ulang, sehingga hasil terakhir tetap terlihat setelah restart —
     * sebelumnya baris ini kembali kosong karena hanya diisi peristiwa.
     */
    private fun renderTest(result: VelumTestResult?): String {
        if (result == null) return getString(R.string.value_none)
        val time = VelumFormat.formatClock(result.atEpochMs)
        return when (result.kind) {
            VelumTestResult.Kind.ACTIVE -> getString(
                R.string.test_on_dc,
                result.colo ?: "?",
                time
            )
            VelumTestResult.Kind.OFF -> getString(R.string.test_off_time, time)
            VelumTestResult.Kind.NO_DATA -> getString(R.string.test_no_data_time, time)
            VelumTestResult.Kind.FAILED -> getString(R.string.test_failed)
        }
    }

    override fun refreshStaticInfo() {
        val prefs = Prefs.of(this)
        setTextIfChanged(infoEndpoint, prefs.effectiveEndpoint ?: getString(R.string.value_none))
        setTextIfChanged(infoTest, renderTest(prefs.lastTest))
        // Subjudul baris endpoint menunjukkan nilai manualnya bila diisi — keputusan
        // yang mematikan proba otomatis harus terlihat, bukan tersembunyi di prefs.
        endpointSub.text = prefs.manualEndpoint ?: getString(R.string.sub_endpoint_manual)
    }

    override fun onConnectedVisual() {
        if (::updatePopup.isInitialized) {
            updatePopup.onTunnelState(Tunnel.State.UP, controller.connectionState)
            updateDialog?.dismiss()
        }
        resetTrafficBaseline()
        startTicker()
        startPulse()
        refreshStaticInfo()
        refreshAlwaysOn()
        renderMessage("")
        // Notifikasi status sengaja TIDAK diposting dari sini. `VelumTunnel.onStateChange`
        // yang melakukannya, supaya tunnel yang tersambung lewat ubin pengaturan cepat
        // atau receiver boot (tanpa Activity sama sekali) tetap punya notifikasi, dan
        // tunnel yang mati di latar tetap dibersihkan — sebelumnya notifikasi "Tersambung"
        // bisa menetap selamanya karena satu-satunya pemanggil `hide()` ada di layar ini.
    }

    /**
     * Mengosongkan pelacak laju sehingga sesi baru (atau layar yang kembali terlihat
     * dengan tunnel UP) memulai pengukuran dari nol. Sampel pertama hanya menjadi dasar
     * hitungan; laju pertama muncul pada sampel kedua (±1 detik dengan polling 1 Hz) dan
     * total sesi muncul seketika karena dibaca langsung dari penghitung kumulatif backend.
     */
    private fun resetTrafficBaseline() {
        rate.reset()
        lastRxBytes = -1L
        lastTxBytes = -1L
        lastTrafficMs = SystemClock.elapsedRealtime()
        staleWarned = false
        setTextIfChanged(infoData, getString(R.string.value_none))
    }

    override fun onDisconnectedVisual() {
        if (::updatePopup.isInitialized) {
            updatePopup.onTunnelState(Tunnel.State.DOWN, controller.connectionState)
            maybeShowUpdate()
        }
        stopTicker()
        stopPulse()
        // Pembersihan notifikasi status lama dilakukan oleh VelumTunnel saat callback
        // backend masuk, bukan di sini: layar bisa saja sudah tidak ada di latar.
        setTextIfChanged(infoDuration, getString(R.string.value_none))
        setTextIfChanged(infoData, getString(R.string.value_none))
        refreshAlwaysOn()
    }

    override fun render(state: Tunnel.State) {
        // Efek samping sudah dijalankan controller; di sini hanya mengganti tampilan,
        // dan tidak menimpa teks status sementara ("Menyambung…", "Memutus…").
        if (controller.busy) return
        when (state) {
            Tunnel.State.UP -> {
                statusView.setText(R.string.status_connected)
                renderMessage("")
                statusView.setTextColor(getColor(R.color.ok))
                statusDot.setBackgroundResource(R.drawable.dot_ok)
                toggleButton.setText(R.string.btn_disconnect)
            }
            else -> {
                statusView.setText(R.string.status_disconnected)
                statusView.setTextColor(getColor(R.color.fg))
                statusDot.setBackgroundResource(R.drawable.dot_off)
                toggleButton.setText(R.string.btn_connect)
            }
        }
    }

    // ---------- Tampilan ----------

    /** Menjalankan tiker hanya bila UI terlihat dan tunnel UP; aman dipanggil berulang. */
    private fun startTicker() {
        if (!visible || controller.state != Tunnel.State.UP) return
        main.removeCallbacks(ticker)
        main.post(ticker)
    }

    private fun stopTicker() {
        main.removeCallbacks(ticker)
    }

    private fun startPulse() {
        if (!visible || controller.state != Tunnel.State.UP) return
        stopPulse()
        pulse = ValueAnimator.ofFloat(1f, 0.3f).apply {
            duration = 900
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { statusDot.alpha = it.animatedValue as Float }
            start()
        }
    }

    private fun stopPulse() {
        pulse?.cancel()
        pulse = null
        statusDot.alpha = 1f
    }

    /**
     * Menampilkan laju trafik (jendela geser 5 dtk) dan total sesi setiap detik selama
     * UP; mendeteksi tunnel basi. Dipanggil tiap tick tiker (1 Hz) — baca penghitung
     * murah, dan tiker mati saat UI tak terlihat, jadi tidak menambah beban latar.
     */
    private fun pollStats() {
        controller.runStats { t ->
            if (controller.state != Tunnel.State.UP) return@runStats
            if (t == null) {
                setTextIfChanged(infoData, getString(R.string.value_none))
                return@runStats
            }
            val nowMs = SystemClock.elapsedRealtime()
            val rates = rate.add(t.rxBytes, t.txBytes, nowMs)
            setTextIfChanged(infoData, renderData(rates, t.rxBytes, t.txBytes))
            if (VelumTrafficDecision.trafficResumed(t.rxBytes, lastRxBytes, t.txBytes, lastTxBytes)) {
                lastRxBytes = t.rxBytes
                lastTxBytes = t.txBytes
                lastTrafficMs = nowMs
                if (staleWarned) renderMessage("")
                staleWarned = false
                return@runStats
            }
            val hsAge = System.currentTimeMillis() - t.latestHandshakeMs
            if (!staleWarned && nowMs - lastTrafficMs >= STALE_MS &&
                (t.latestHandshakeMs == 0L || hsAge > 180_000)
            ) {
                staleWarned = true
                setMessage(getString(R.string.stale_warn))
            }
        }
    }

    /** Menghindari invalidasi/redraw ketika ticker menghasilkan nilai yang sama. */
    private fun setTextIfChanged(view: TextView, value: CharSequence) {
        if (view.text != value) view.text = value
    }

    /**
     * Merangkai baris Data: laju (jendela geser) + total sesi. Total dibaca langsung
     * dari penghitung kumulatif backend, jadi terlihat sejak sampel pertama; laju `null`
     * berarti belum ada dua sampel — ditampilkan sebagai "—", jujur daripada mengarang.
     */
    private fun renderData(rates: VelumRate.Rates?, rxTotal: Long, txTotal: Long): String {
        val laju = if (rates == null) {
            getString(R.string.value_none)
        } else {
            getString(
                R.string.data_format,
                VelumFormat.formatBytes(rates.rxBps.toLong()),
                VelumFormat.formatBytes(rates.txBps.toLong())
            )
        }
        val total = getString(
            R.string.data_total_format,
            VelumFormat.formatBytes(rxTotal),
            VelumFormat.formatBytes(txTotal)
        )
        return "$laju\n$total"
    }

    private companion object {
        const val TAG = "Velum"

        /** Deteksi basi: tanpa perubahan trafik selama ini (ms) + handshake tua/tiada. */
        const val STALE_MS = 30_000L

        /** Sesi foreground bertahan lintas rotasi, tetapi reset saat aplikasi dibuka lagi. */
        val appUpdateSession = UpdatePopupSession()
        const val UPDATE_POPUP_DELAY_MS = 2_000L
    }
}
