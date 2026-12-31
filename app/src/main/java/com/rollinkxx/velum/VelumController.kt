package com.rollinkxx.velum

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.IOException
import com.wireguard.android.backend.Tunnel
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Orkestrasi koneksi & uji: memutuskan **apa** yang dilakukan, sementara
 * [MainActivity] hanya merender **bagaimana** hasilnya ditampilkan.
 *
 * **Batas umur kelas ini (jujur, sebelumnya dokumennya mengklaim sebaliknya):**
 * controller dibuat per-Activity dan dimatikan di `onDestroy`, jadi ia TIDAK bertahan
 * saat layar dibuat ulang. Yang membuatnya tidak merusak adalah keadaan koneksi tidak
 * lagi disimpan di sini:
 * - status & durasi tunnel hidup di [VelumTunnel] (umur proses),
 * - hasil uji terakhir hidup di [Prefs],
 * - [prevState] diawali dari status tunnel yang sebenarnya, sehingga layar yang baru
 *   tidak menganggap "sudah UP sejak tadi" sebagai transisi baru (tidak ada lagi
 *   durasi yang direset ke 00:00 dan auto-uji yang berjalan ulang tiap rotasi).
 *
 * **Aturan thread kelas ini:** tidak ada satu pun `ui.*` yang dipanggil langsung.
 * Semua lewat [onUi], yang menjalankan segera bila pemanggil sudah di main thread dan
 * mengantre bila tidak. Alasannya nyata, bukan gaya: jalur ulangan uji memanggil
 * `runTraceTest` dari `testWorker`, dan dulu baris itu menulis `TextView` dari thread
 * latar — kebetulan tidak crash hanya karena kedua view targetnya berukuran tetap,
 * bukan karena benar.
 */
class VelumController(context: Context, private val ui: Ui) {

    /** Koneksi gagal setelah seluruh kandidat habis tanpa handshake WireGuard baru. */
    private class HandshakeFailedException :
        IOException("endpoint WireGuard tidak menghasilkan handshake")

    /** Semua hal yang bisa diminta controller kepada UI. */
    interface Ui {
        fun setBusy(state: ConnectionUiState)
        fun setStatusText(resId: Int)
        fun setMessageRes(resId: Int)
        fun setMessage(text: String)
        fun setTestTextRes(resId: Int)
        fun showTest(result: VelumTestResult?)
        fun render(state: Tunnel.State)
        fun onConnectedVisual()
        fun onDisconnectedVisual()
        /** Dipanggil pada worker tepat sebelum backend tunnel diturunkan. */
        fun onBeforeDisconnect() {}
        /** Konfirmasi shutdown: sesi statistik hanya diakhiri bila down() berhasil. */
        fun onAfterDisconnect(success: Boolean) {}
        fun refreshStaticInfo()
    }

    private val app = context.applicationContext
    private val prefs = Prefs.of(app)
    private val main = Handler(Looper.getMainLooper())
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
    /** Terpisah dari [worker] agar uji yang lambat tidak menahan Sambungkan/Putuskan. */
    private val testWorker: ExecutorService = Executors.newSingleThreadExecutor()

    /**
     * Pekerjaan shutdown (`down`/reset) berjalan di executor SENDIRI (N-02).
     *
     * Sebelumnya `down` mengantre di [worker] yang sama dengan registrasi/proba, sehingga
     * menekan "Putuskan" saat fase "Mendaftarkan"/"Menguji endpoint" tetap berstatus
     * DISCONNECTING sampai permintaan HTTP selesai — puluhan detik pada jaringan blackhole.
     * Pemisahan ini tidak membuka balapan baru: seluruh penulisan keadaan tetap dijaga
     * `stale(gen)`, `markUpIfCurrent` menolak generasi lama, dan `VelumTunnel.down()` sudah
     * `@Synchronized` sehingga transisi tunnel tetap berurutan.
     */
    private val shutdownWorker: ExecutorService = Executors.newSingleThreadExecutor()

    private val connectionUi = ConnectionUiStateMachine()

    val busy: Boolean get() = connectionUi.busy
    val connectionState: ConnectionUiState get() = connectionUi.state

    /** Status tunnel terakhir yang diketahui (sumber: backend WireGuard). */
    val state: Tunnel.State get() = VelumTunnel.state

    /**
     * Diawali dari status tunnel yang SEBENARNYA, bukan dari `DOWN` tetap.
     *
     * Bila layar dibuat ulang saat tunnel masih UP, nilai awal `DOWN` membuat
     * `applyCurrentState()` melihat transisi DOWN->UP yang tidak pernah terjadi:
     * durasi direset, auto-uji dijalankan ulang, dan notifikasi diposting lagi.
     */
    private var prevState: Tunnel.State = VelumTunnel.state

    private var testedSinceUp = false

    /** Atomik: dinaikkan dari main thread DAN dari `testWorker`, jadi tidak boleh `++` polos. */
    private val testJobId = AtomicInteger(0)

    /** Generation connect yang memiliki indikator busy; completion lama tidak boleh memadamkan yang baru. */
    private val activeConnectGen = AtomicInteger(0)
    /** Operasi handshake dapat dibatalkan saat intent sambung digantikan oleh aksi lebih baru. */
    private val connectionOperation = ConnectionOperationSlot<VelumAsyncConnection.Operation>()

    /**
     * Registrasi yang dibuat oleh connect ini. Registrasi yang sudah berhasil disimpan
     * secara atomik tetap dipertahankan bila transport/handshake gagal; penanda ini hanya
     * dipakai untuk membersihkan registrasi saat operasi dibatalkan sebelum dicoba.
     */
    @Volatile
    private var pendingNewRegistration: Pair<String?, String?>? = null

    @Volatile
    private var pendingTest: Runnable? = null

    /** Ada uji yang hasilnya belum pernah ditampilkan (dipakai membersihkan baris "Menunggu data…"). */
    @Volatile
    private var testInFlight = false

    /** Status utama sementara saat pengguna menekan tombol Uji koneksi. */
    @Volatile
    private var buttonTestStatusShown = false

    /**
     * Menekan auto-uji selama pemutaran endpoint. Diset/lepas lewat [onUi] (lihat
     * [rotateEndpointAndReconnect]) supaya urutannya pasti terhadap applyState.
     */
    @Volatile
    private var testSuppressAuto = false

    /*
     * Generasi niat pengguna TIDAK disimpan di sini lagi: ia milik proses dan dipegang
     * [VelumTunnel.bumpIntent]/[VelumTunnel.intentStale]. Versi per-controller yang lama
     * hanya menutup race antar-pekerjaan di dalam satu layar (Sambungkan vs Putuskan vs
     * Daftar ulang), tetapi tidak terhadap pelaku lain yang ikut menulis `wasUp` dan
     * hidup/matinya [ReconnectMonitor] — ubin pengaturan cepat dan receiver boot.
     * Akibatnya nyata: pengguna memutus lewat ubin, lalu ekor `connect()` milik layar
     * menulis `wasUp = true` dan menyalakan monitor lagi, sehingga tunnel yang baru
     * dimatikan membangkitkan dirinya sendiri pada peristiwa jaringan berikutnya.
     */

    /** Controller sudah dimatikan: jangan sentuh UI, jangan jadwalkan ulangan baru. */
    @Volatile
    private var dead = false

    private val tunnelListener: (Tunnel.State) -> Unit = { newState ->
        main.post { applyState(newState) }
    }

    init {
        VelumTunnel.setListener(tunnelListener)
    }

    /**
     * Melepas semua kaitan. Dipanggil dari `MainActivity.onDestroy`.
     *
     * `shutdown()` dipakai, BUKAN `shutdownNow()`: menginterupsi thread yang sedang berada
     * di dalam `VelumTunnel.up()` berarti memotong pembangunan tunnel di tengah jalan —
     * lebih berbahaya daripada membiarkan operasi yang sudah dimulai selesai. Hasilnya
     * sekadar tidak dirender, karena [dead] sudah menutup jalur ke UI.
     */
    fun destroy() {
        dead = true
        VelumTunnel.clearListenerIf(tunnelListener)
        cancelPendingTest()
        worker.shutdown()
        testWorker.shutdown()
        shutdownWorker.shutdown()
    }

    /**
     * Satu-satunya jalur ke UI: jalankan segera bila sudah di main thread, antre bila tidak.
     * Membuat kesalahan "menyentuh view dari thread latar" tidak mungkin terulang,
     * apa pun thread pemanggilnya.
     */
    private fun onUi(block: () -> Unit) {
        if (dead) return
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post { if (!dead) block() }
    }

    /**
     * Menaikkan generasi niat **proses** dan mengembalikan angka yang harus dipegang
     * pekerjaan latar. Hanya dipanggil dari main thread (semua pemicu aksi berasal dari
     * klik/kallback UI). Pelaku lain — ubin pengaturan cepat, receiver boot — memakai
     * pencacah yang sama di [VelumTunnel], jadi urutan niat bersifat global.
     */
    private fun nextIntent(): Int = VelumTunnel.bumpIntent()

    /**
     * Menyerahkan pekerjaan latar dengan aman.
     *
     * `ExecutorService.execute` melempar `RejectedExecutionException` setelah `shutdown()`,
     * dan itu terjadi di main thread → crash. Jalurnya nyata: rotasi layar saat
     * [refreshStateAsync] berjalan membuat `onDone` memanggil [connect] pada controller
     * yang baru saja dimatikan. Jadi penyerahan selalu diperiksa, dan sisa race antara
     * pemeriksaan dan penyerahan ditelan di sini — bukan dibiarkan jadi crash.
     */
    private fun submit(executor: ExecutorService, block: () -> Unit) {
        if (dead) return
        try {
            executor.execute(block)
        } catch (_: RejectedExecutionException) {
            VelumLog.i(TAG, "pekerjaan dilewati: controller sudah dimatikan")
        }
    }

    /**
     * Apakah pekerjaan dengan generasi [gen] sudah digantikan niat yang lebih baru —
     * dari layar ini maupun dari pelaku lain (ubin pengaturan cepat, receiver boot).
     */
    private fun stale(gen: Int) = VelumTunnel.intentStale(gen)

    // ---------- Status ----------

    /**
     * Terapkan status: efek samping selalu jalan, teks status mengikuti UI.
     * Selalu dipanggil dari main thread; [onUi] tetap dipakai agar aturan
     * "tidak ada `ui.*` langsung" berlaku seragam dan tidak bergantung pada ingatan.
     */
    private fun applyState(newState: Tunnel.State) {
        if (newState != prevState) {
            prevState = newState
            if (newState == Tunnel.State.UP) {
                onUi { ui.onConnectedVisual() }
                if (!testedSinceUp && !testSuppressAuto && prefs.isRegistered) {
                    testedSinceUp = true
                    runTraceTest(fromButton = false)
                }
            } else {
                testedSinceUp = false
                cancelPendingTest()
                onUi { ui.onDisconnectedVisual() }
            }
        }
        onUi { ui.render(newState) }
    }

    /** Terapkan status yang diketahui saat ini ke UI (mis. setelah Activity hidup lagi). */
    fun applyCurrentState() = applyState(VelumTunnel.state)

    /** Sinkronkan status dengan backend di latar, lalu jalankan [onDone] di main thread. */
    fun refreshStateAsync(onDone: () -> Unit) {
        submit(worker) {
            runCatching { VelumTunnel.refreshState(app) }
            main.post {
                if (dead) return@post // layar sudah ditutup: jangan sentuh UI, jangan lanjut
                // Callback backend dapat berubah setelah worker membaca state. Render sumber
                // proses saat callback main benar-benar dijalankan, bukan snapshot basi.
                applyState(VelumTunnel.state)
                onDone()
            }
        }
    }

    // ---------- Aksi ----------

    /** Intent persetujuan VPN bila belum diberikan; null bila sudah boleh menyambung. */
    fun vpnIntent(): Intent? = VpnService.prepare(app)

    fun connect() {
        VelumLog.i(TAG, "sambung: dimulai")
        val gen = nextIntent()
        connectionOperation.take()?.cancel()
        pendingNewRegistration = null
        activeConnectGen.set(gen)
        setConnectionUiState(ConnectionUiState.CONNECTING)
        onUi { ui.setMessage("") }
        submit(worker) {
            var handedOff = false
            try {
                if (stale(gen)) return@submit
                if (prefs.isRegistered && !prefs.warpEnabled) {
                    // Akun era lama tanpa flag WARP: coba sembuhkan otomatis (fail-safe,
                    // kegagalan tidak boleh menghalangi penyambungan).
                    try {
                        VelumApi.ensureWarpEnabled(prefs)
                        onUi { ui.refreshStaticInfo() }
                    } catch (e: Exception) {
                        VelumLog.w(TAG, "auto-heal akun gagal, lanjut tanpa heal", e)
                    }
                }
                if (stale(gen)) return@submit
                if (!prefs.isRegistered) {
                    onUi { ui.setStatusText(R.string.status_registering) }
                    try {
                        registerWithRetry { stale(gen) }
                        pendingNewRegistration = prefs.deviceId to prefs.token
                    } catch (e: Exception) {
                        // Niat yang lebih baru (batal/putus) sudah memenangkan jalur ini:
                        // kegagalan registrasi tidak boleh menulis state UI lagi.
                        if (stale(gen)) return@submit
                        fail(R.string.err_register, e)
                        return@submit
                    }
                }
                if (stale(gen)) {
                    if (VelumTunnel.desiredUp) {
                        pendingNewRegistration = null
                    } else {
                        cleanupPendingNewRegistration()
                    }
                    return@submit
                }
                onUi { ui.setStatusText(R.string.status_probing) }
                EndpointProbe.refresh(prefs)
                if (stale(gen)) {
                    if (VelumTunnel.desiredUp) {
                        pendingNewRegistration = null
                    } else {
                        cleanupPendingNewRegistration()
                    }
                    return@submit
                }
                onUi {
                    ui.setStatusText(R.string.status_connecting)
                    ui.refreshStaticInfo()
                }
                val callbackDelivered = AtomicBoolean(false)
                val operationRef = AtomicReference<VelumAsyncConnection.Operation?>(null)
                // Coordinator berskala proses, bukan worker milik controller: rotasi layar
                // menghancurkan controller (destroy() mematikan worker-nya), dan dulu hal itu
                // membatalkan sambungan lalu menurunkan tunnel. Niat pengguna hanya
                // dibatalkan oleh niat yang lebih baru (stale), bukan oleh siklus hidup UI;
                // jalur ke UI tetap tertutup lewat onUi saat controller sudah mati.
                val operation = VelumAsync.connection().connect(
                    context = app,
                    prefs = prefs,
                    maxWaitMs = CONNECT_HANDSHAKE_WAIT_MS,
                    externallyCancelled = { stale(gen) }
                ) { connected ->
                    callbackDelivered.set(true)
                    finishConnect(gen, operationRef.get(), connected)
                }
                operationRef.set(operation)
                connectionOperation.set(operation)
                handedOff = true
                if (callbackDelivered.get()) {
                    connectionOperation.complete(operation)
                } else if (stale(gen) && connectionOperation.complete(operation)) {
                    operation.cancel()
                }
            } catch (e: Exception) {
                finishConnectFailure(gen, e)
            } finally {
                if (!handedOff) finishConnectBusy(gen)
            }
        }
    }

    /** Finalisasi koneksi dari worker async; seluruh UI tetap dialihkan lewat [onUi]. */
    private fun finishConnect(
        gen: Int,
        operation: VelumAsyncConnection.Operation?,
        connected: Boolean
    ) {
        if (operation != null) connectionOperation.complete(operation)
        if (stale(gen)) {
            finishConnectBusy(gen)
            return
        }
        try {
            if (!connected) throw HandshakeFailedException()
            if (!VelumTunnel.markUpIfCurrent(prefs, gen)) {
                if (stale(gen)) return
                throw IOException("memo koneksi tidak dapat disimpan")
            }
            pendingNewRegistration = null
            rememberWorkingEndpoint()
            ReconnectMonitor.ensure(app)
            onUi { applyState(VelumTunnel.state) }
        } catch (e: Exception) {
            finishConnectFailure(
                gen,
                e,
                preserveRegistration = e is HandshakeFailedException
            )
        } finally {
            finishConnectBusy(gen)
        }
    }

    private fun finishConnectFailure(
        gen: Int,
        error: Exception,
        preserveRegistration: Boolean = false
    ) {
        if (stale(gen)) {
            if (VelumIntentPolicy.shouldDownAfterFailedConnect(true, VelumTunnel.desiredUp)) {
                runCatching { VelumTunnel.down(app) }
            }
            VelumLog.i(TAG, "kegagalan sambung diabaikan: ada niat pengguna yang lebih baru", error)
        } else {
            VelumTunnel.clearUpIfCurrent(prefs, gen)
            ReconnectMonitor.stop(app)
            runCatching { VelumTunnel.down(app) }
            if (preserveRegistration) {
                // Registrasi WARP sudah dikomit sebagai satu transaksi. Gagal handshake
                // hanya membuktikan jalur UDP/endpoint tidak berhasil, bukan registrasinya
                // tidak valid. Pertahankan kredensial dan endpoint agar pengguna dapat retry.
                pendingNewRegistration = null
            } else {
                // Kegagalan sebelum bukti handshake (mis. konfigurasi/penyimpanan) tetap
                // membersihkan registrasi baru agar percobaan berikutnya dapat mendaftar ulang.
                cleanupPendingNewRegistration()
            }
            fail(R.string.err_connect, error)
        }
        finishConnectBusy(gen)
    }

    /**
     * Hapus registrasi yang baru dibuat connect ini bila nilainya masih milik
     * registrasi tersebut. Best-effort: kegagalan jaringan tidak boleh menahan
     * pembersihan tunnel/UI.
     */
    private fun cleanupPendingNewRegistration() {
        val registration = pendingNewRegistration ?: return
        pendingNewRegistration = null
        val (id, token) = registration
        if (id == null || token == null) return
        if (prefs.deviceId != id || prefs.token != token) return
        runCatching {
            VelumApi.unregister(prefs) { prefs.deviceId == id && prefs.token == token }
        }.onFailure { VelumLog.w(TAG, "gagal membersihkan registrasi yang dibatalkan", it) }
    }

    /**
     * Registrasi dengan satu kali ulangan berjeda, khusus untuk kegagalan jaringan.
     * Jaringan yang baru saja bangun (habis boot, baru ganti Wi-Fi/data) sering gagal
     * pada percobaan pertama; penolakan dari server tidak pernah diulang karena
     * mengulang permintaan ke klien yang ditolak tidak ada gunanya.
     *
     * [cancelled] diteruskan ke jalur HTTP dan ke jeda, dan total waktunya dibatasi
     * [VelumRegistrationRetry.BUDGET_MS] agar UI tidak menunggu puluhan detik (N-02).
     */
    private fun registerWithRetry(cancelled: () -> Boolean) {
        VelumRegistrationRetry.run(
            cancelled = cancelled,
            register = { remainingMs -> VelumApi.register(prefs, cancelled, remainingMs) }
        )
    }

    fun disconnect() = disconnectInternal(cancelled = false)

    /**
     * Batalkan operasi connect yang sedang berjalan. Hanya berlaku pada fase CONNECTING;
     * fase DISCONNECTING tidak boleh dibatalkan dengan tombol yang sama.
     */
    fun cancelConnect() {
        if (connectionUi.state != ConnectionUiState.CONNECTING) return
        // Naikkan generation SEBELUM Operation.cancel(): callback cancel berjalan
        // sinkron dan harus melihat operasi ini sudah stale, bukan sebagai kegagalan
        // connect yang masih berlaku (yang bisa memanggil down/unregister di UI thread).
        val gen = VelumTunnel.bumpIntent(false)
        val cancelled = connectionUi.cancelConnect {
            connectionOperation.take()?.cancel()
        }
        if (!cancelled) return
        disconnectInternal(
            cancelled = true,
            operationAlreadyCancelled = true,
            intentGen = gen
        )
    }

    private fun disconnectInternal(
        cancelled: Boolean,
        operationAlreadyCancelled: Boolean = false,
        intentGen: Int? = null
    ) {
        // Main thread hanya menaikkan generasi (atomik). Commit disk dan lock tunnel
        // dijalankan di worker agar tidak memblokir UI / memicu ANR.
        val gen = intentGen ?: VelumTunnel.bumpIntent(false)
        // Set fase sebelum cancel: callback Operation.cancel() berjalan sinkron dan
        // tidak boleh sempat menyalakan tombol/merender status IDLE.
        setConnectionUiState(ConnectionUiState.DISCONNECTING)
        if (!operationAlreadyCancelled) connectionOperation.take()?.cancel()
        // Putuskan juga harus membatalkan retry uji yang tertunda; jika tidak, retry
        // dapat menulis kembali status uji setelah tunnel sudah dimatikan pengguna.
        cancelPendingTest()
        onUi {
            ui.setStatusText(
                if (cancelled) R.string.status_cancelling else R.string.status_disconnecting
            )
        }
        ReconnectMonitor.stop(app)
        submit(shutdownWorker) {
            if (VelumTunnel.intentStale(gen)) return@submit
            val persisted = VelumTunnel.clearUpIfCurrent(prefs, gen)
            if (VelumTunnel.intentStale(gen)) return@submit
            if (VelumIntentPolicy.shouldReportCancelFailure(persisted)) {
                VelumLog.w(TAG, if (cancelled) "niat batal tidak dapat disimpan" else "niat putus tidak dapat disimpan")
            }
            try {
                ui.onBeforeDisconnect()
                VelumTunnel.down(app)
                ui.onAfterDisconnect(success = true)
                if (cancelled) cleanupPendingNewRegistration()
                onUi {
                    setConnectionUiState(ConnectionUiState.IDLE)
                    applyState(VelumTunnel.state)
                    if (cancelled) {
                        ui.setMessageRes(R.string.msg_connect_cancelled)
                    } else if (VelumIntentPolicy.shouldReportCancelFailure(persisted)) {
                        ui.setMessage(
                            messageFor(
                                R.string.err_disconnect,
                                IOException("niat putus tidak dapat disimpan")
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                // A failed shutdown means the system may still be routing traffic through
                // the VPN. Keep its statistics session active as well.
                ui.onAfterDisconnect(success = false)
                onUi {
                    setConnectionUiState(ConnectionUiState.IDLE)
                    applyState(VelumTunnel.state)
                    ui.setMessage(messageFor(R.string.err_disconnect, e))
                }
            }
        }
    }

    /**
     * Menghapus registrasi dan SELURUH state lokal (endpoint manual, split tunneling,
     * memo `wasUp`, hasil uji) setelah tunnel benar-benar turun. Unregister server
     * best-effort; data lokal selalu dibersihkan agar pengguna tidak terjebak pada
     * konfigurasi lama yang tidak lagi memiliki UI.
     *
     * Berjalan di worker. Jika `down()` gagal, registrasi TIDAK dihapus: tunnel yang
     * masih hidup dengan kredensial terhapus adalah keadaan yang lebih buruk.
     */
    fun factoryReset() {
        if (busy) return
        val gen = VelumTunnel.bumpIntent(false)
        connectionOperation.take()?.cancel()
        setConnectionUiState(ConnectionUiState.DISCONNECTING)
        cancelPendingTest()
        ReconnectMonitor.stop(app)
        submit(shutdownWorker) {
            if (VelumTunnel.intentStale(gen)) return@submit
            VelumTunnel.clearUpIfCurrent(prefs, gen)
            if (VelumTunnel.intentStale(gen)) return@submit
            val down = runCatching {
                ui.onBeforeDisconnect()
                VelumTunnel.down(app)
            }
            if (down.isFailure) {
                ui.onAfterDisconnect(success = false)
                onUi {
                    setConnectionUiState(ConnectionUiState.IDLE)
                    applyState(VelumTunnel.state)
                    ui.setMessage(
                        messageFor(
                            R.string.err_reset,
                            down.exceptionOrNull() as? Exception
                                ?: IOException("gagal memutuskan tunnel")
                        )
                    )
                }
                return@submit
            }
            ui.onAfterDisconnect(success = true)
            if (!VelumIntentPolicy.shouldUnregister(VelumTunnel.intentStale(gen))) return@submit
            runCatching { VelumApi.unregister(prefs) { !VelumTunnel.intentStale(gen) } }
                .onFailure { VelumLog.w(TAG, "gagal menghapus registrasi server saat reset", it) }
            if (VelumTunnel.intentStale(gen)) return@submit
            val cleared = runCatching { prefs.clearAll() }
            onUi {
                setConnectionUiState(ConnectionUiState.IDLE)
                applyState(Tunnel.State.DOWN)
                ui.refreshStaticInfo()
                ui.showTest(null)
                val error = cleared.exceptionOrNull()
                if (error == null) {
                    pendingNewRegistration = null
                    ui.setMessageRes(R.string.reset_done)
                } else {
                    ui.setMessage(
                        messageFor(
                            R.string.err_reset,
                            error as? Exception ?: IOException("gagal membersihkan penyimpanan")
                        )
                    )
                }
            }
        }
    }

    /** Terjemahan hasil uji untuk UI (dipakai juga saat memulihkan pesan setelah rotasi). */
    fun testMessage(result: VelumTestResult): String = messageFor(result)

    /** Uji koneksi yang dipicu pengguna (tombol Uji koneksi). */
    fun runTest() {
        if (busy) return
        runTraceTest(fromButton = true)
    }

    // ---------- Uji trace ----------

    /**
     * Menjalankan uji trace; dipakai tombol Uji koneksi dan auto-uji saat tersambung.
     *
     * Uji SENGAJA tidak langsung menembak jaringan: `State.UP` dari backend hanya berarti
     * antarmuka TUN sudah dibuat, belum tentu handshake WireGuard-nya selesai. Permintaan
     * yang keluar sebelum handshake (atau memakai soket sisa sesi sebelum VPN aktif) tidak
     * lewat WARP — dulu hasilnya "Belum lewat Velum" palsu, sekarang juga diketahui muncul
     * sebagai galat DNS menyesatkan ("Unable to resolve host ...") yang membuat pengguna
     * menyalahkan jaringannya sendiri.
     *
     * **Bisa dipanggil dari main thread ATAU dari `testWorker`** (jalur ulangan). Karena
     * itu setiap sentuhan UI di sini wajib lewat [onUi].
     */
    private fun runTraceTest(fromButton: Boolean, attempt: Int = 0) {
        cancelPendingTest(invalidate = false)
        val job = testJobId.incrementAndGet()
        testInFlight = true
        if (fromButton) {
            buttonTestStatusShown = true
            onUi {
                // Status besar tetap menyatakan PROSES, bukan hasil. Sebelumnya di sini
                // dipasang test_on ("Aktif — lalu lintas lewat Velum"), sehingga menekan
                // Uji koneksi saat tunnel putus sempat mengklaim aktif selama uji.
                ui.setStatusText(R.string.test_running)
                ui.setMessage("")
            }
        }
        onUi { ui.setTestTextRes(R.string.test_waiting) }
        submit(testWorker) {
            val waitMs = if (attempt == 0) HANDSHAKE_WAIT_MS else HANDSHAKE_WAIT_RETRY_MS
            // Handshake dari sesi sebelumnya tidak boleh mengesahkan endpoint sesi ini.
            val baseline = VelumTunnel.upSinceEpochMs.takeIf { it > 0L }?.minus(1L) ?: 0L
            val ready = awaitHandshake(waitMs, baseline)
            val tunnelUp = VelumTunnel.state == Tunnel.State.UP
            // Handshake = bukti pertama ada data yang benar-benar lewat; hanya sejak itu
            // endpoint ini layak dicatat sebagai "terbukti bekerja".
            if (ready) rememberWorkingEndpoint()
            var trace: VelumTrace.TraceInfo? = null
            var error: String? = null
            if (tunnelUp && ready) {
                onUi { ui.setTestTextRes(R.string.test_running) }
                try {
                    trace = VelumApi.fetchTrace()
                } catch (e: Exception) {
                    error = e.message ?: e.javaClass.simpleName
                }
            }
            main.post { publishTestResult(job, tunnelUp, ready, trace, error, fromButton, attempt) }
        }
    }

    /**
     * Menunggu handshake WireGuard pertama (bukti tunnel benar-benar bisa dilewati).
     * Blocking — latar saja.
     *
     * Sengaja TIDAK mengembalikan "siap" hanya karena antarmuka UP: itu sumber kegagalan
     * senyap yang sudah terbukti di lapangan (lihat dokumen kelas ini).
     */
    private fun awaitHandshake(maxWaitMs: Long, baselineMs: Long = 0L): Boolean {
        return VelumConnectionContract.awaitHandshake(app, maxWaitMs, baselineMs) { dead }
    }

    /** Mencatat endpoint otomatis yang terbukti menghasilkan handshake (bukti > perkiraan RTT). */
    private fun rememberWorkingEndpoint() {
        val next = VelumProbePolicy.workingEndpointAfterHandshake(
            effective = prefs.effectiveEndpoint,
            manualEndpoint = prefs.manualEndpoint,
            existingWorking = prefs.workingEndpoint
        ) ?: return
        if (prefs.workingEndpoint != next) {
            prefs.workingEndpoint = next
            VelumLog.d(TAG, "endpoint terbukti bekerja: $next")
        }
    }

    /** Menampilkan hasil uji; hasil dari uji yang sudah usang/turun tidak pernah ditulis. */
    private fun publishTestResult(
        job: Int,
        tunnelUp: Boolean,
        handshakeReady: Boolean,
        trace: VelumTrace.TraceInfo?,
        error: String?,
        fromButton: Boolean,
        attempt: Int
    ) {
        if (job != testJobId.get()) return // uji ini sudah dibatalkan/diganti uji baru
        testInFlight = false
        when (
            VelumTestDecision.decide(
                tunnelUp = tunnelUp,
                handshakeReady = handshakeReady,
                trace = trace,
                error = error,
                attempt = attempt,
                maxAttempts = MAX_TEST_ATTEMPTS
            )
        ) {
            TestAction.RETRY -> {
                val rotate = !handshakeReady
                val retry = Runnable {
                    if (dead) return@Runnable
                    submit(testWorker) {
                        if (dead) return@submit
                        // Tanpa handshake, mengulang saja tidak menolong: endpoint lain
                        // dicoba lebih dulu. Ini penambal nyata untuk jaringan yang
                        // memblokir endpoint WARP tertentu.
                        if (rotate) rotateEndpointAndReconnect()
                        runTraceTest(fromButton, attempt + 1)
                    }
                }
                pendingTest = retry
                main.postDelayed(retry, TEST_RETRY_MS)
            }
            // Tunnel turun di tengah uji: hasil dibuang, baris uji dikembalikan ke hasil sah
            // terakhir, dan pesan sementara dibersihkan agar tidak tertinggal.
            TestAction.DROP -> {
                onUi {
                    ui.showTest(prefs.lastTest)
                    if (fromButton) {
                        buttonTestStatusShown = false
                        ui.render(VelumTunnel.state)
                    }
                }
            }
            TestAction.PUBLISH, TestAction.PUBLISH_NO_DATA -> {
                val result = VelumTestResult.of(
                    handshakeReady = handshakeReady,
                    trace = trace,
                    error = error,
                    atEpochMs = System.currentTimeMillis()
                )
                prefs.lastTest = result
                onUi {
                    ui.showTest(result)
                    // Hasil ACTIVE/OFF/NO_DATA/FAILED harus selalu terlihat. Sebelumnya
                    // hanya NO_DATA yang diberitahukan, sehingga keadaan "tunnel UP tetapi
                    // egress bukan WARP" tampil seolah tersambung dan aman.
                    ui.setMessage(messageFor(result))
                    if (fromButton) {
                        buttonTestStatusShown = false
                        ui.render(VelumTunnel.state)
                    }
                }
            }
        }
    }

    /** Pesan rincian untuk tombol Uji koneksi; baris "Uji terakhir" memakai data yang sama. */
    private fun messageFor(result: VelumTestResult): String = when (result.kind) {
        VelumTestResult.Kind.ACTIVE -> app.getString(R.string.test_on)
        VelumTestResult.Kind.OFF -> app.getString(R.string.test_off)
        VelumTestResult.Kind.NO_DATA -> app.getString(R.string.test_no_data_hint)
        VelumTestResult.Kind.FAILED ->
            app.getString(R.string.err_network, result.detail ?: "?")
    }

    /**
     * Memutar endpoint lalu menyambung ulang: penambal untuk jaringan yang tidak
     * meneruskan endpoint WARP tertentu (antarmuka UP, handshake tidak pernah terjadi).
     *
     * Berjalan di `testWorker`. Down+up dilakukan lewat [VelumTunnel.restart] supaya
     * atomik terhadap pelaku lain (layar utama, ubin, pemantau jaringan) — pasangan yang
     * dipanggil terpisah bisa disela `down` milik pengguna dan berakhir menghidupkan
     * tunnel yang baru saja diminta mati.
     *
     * Auto-uji ditekan SEBELUM operasi ini berjalan dan dilepas sesudahnya, lewat [onUi]
     * yang mengantre ke main thread secara FIFO: `testSuppressAuto = true` pasti
     * diproses sebelum applyState(DOWN/UP), dan `= false` pasti sesudahnya. Tanpa itu,
     * uji akan berjalan dua kali — sekali dari sini, sekali lagi dari perubahan status.
     */
    private fun rotateEndpointAndReconnect() {
        if (!prefs.wasUp || !prefs.isRegistered) return // pengguna memutus di tengah jalan
        val current = prefs.effectiveEndpoint
        onUi {
            testSuppressAuto = true
            ui.setTestTextRes(R.string.test_searching)
        }
        try {
            if (!EndpointProbe.rotate(prefs, current)) {
                // Jujur tentang artinya: rotasi bisa gagal karena tidak ada kandidat lain
                // yang terukur, ATAU karena host efektif hasilnya sama dengan yang gagal.
                // Keduanya berarti uji ulang memakai host yang sama — bukan "endpoint lama"
                // seolah tidak ada yang berubah di Prefs.
                VelumLog.w(TAG, "endpoint efektif tidak berpindah; uji ulang memakai host yang sama")
                return
            }
            if (!VelumConnectionContract.reconnect(app, prefs, HANDSHAKE_WAIT_RETRY_MS) { !prefs.wasUp }) {
                VelumLog.w(TAG, "rotasi endpoint tidak menghasilkan handshake")
            }
            onUi { ui.refreshStaticInfo() }
        } catch (e: Exception) {
            VelumLog.w(TAG, "putar endpoint & sambung ulang gagal", e)
        } finally {
            onUi { testSuppressAuto = false }
        }
    }

    /**
     * Membatalkan uji tertunda; [invalidate] juga membatalkan hasil uji yang sedang jalan.
     *
     * Bila ada uji yang batal di tengah jalan, baris "Uji terakhir" dikembalikan ke hasil
     * sah terakhir — sebelumnya ia bisa tertinggal selamanya di "Menunggu data…" karena
     * hasil yang dibatalkan tidak pernah ditampilkan (keluhan nyata di perangkat).
     */
    private fun cancelPendingTest(invalidate: Boolean = true) {
        if (invalidate) testJobId.incrementAndGet()
        pendingTest?.let { main.removeCallbacks(it) }
        pendingTest = null
        if (invalidate && (testInFlight || buttonTestStatusShown)) {
            val wasInFlight = testInFlight
            testInFlight = false
            onUi {
                if (wasInFlight) ui.showTest(prefs.lastTest)
                if (buttonTestStatusShown) {
                    buttonTestStatusShown = false
                    ui.render(VelumTunnel.state)
                }
            }
        }
    }

    private fun setConnectionUiState(value: ConnectionUiState) {
        when (value) {
            ConnectionUiState.IDLE -> connectionUi.finish()
            ConnectionUiState.CONNECTING -> connectionUi.beginConnecting()
            ConnectionUiState.DISCONNECTING -> connectionUi.beginDisconnecting()
        }
        onUi { ui.setBusy(value) }
    }

    /**
     * Selesaikan fase busy milik satu generation connect. Bila pengguna sudah
     * membatalkan (fase DISCONNECTING), biarkan disconnect yang menutupnya —
     * jangan menyalakan kembali tombol di tengah proses down().
     */
    private fun finishConnectBusy(gen: Int) {
        if (!activeConnectGen.compareAndSet(gen, 0)) return
        if (connectionUi.state == ConnectionUiState.DISCONNECTING) return
        onUi { setConnectionUiState(ConnectionUiState.IDLE) }
    }

    /** Tampilkan kegagalan dengan pesan yang sesuai jenisnya (bukan sekadar teks exception). */
    private fun fail(resId: Int, e: Exception) {
        // Jejak kegagalan tanpa data sensitif: tanpa ini kegagalan sambung tidak
        // meninggalkan baris log sama sekali dan penyebabnya mustahil diatribusikan.
        VelumLog.w(TAG, "sambung gagal: ${VelumError.kindOf(e)}/${e.javaClass.simpleName}")
        onUi {
            setConnectionUiState(ConnectionUiState.IDLE)
            applyState(VelumTunnel.state)
            ui.setMessage(messageFor(resId, e))
        }
    }

    private fun messageFor(resId: Int, e: Exception): String {
        val detail = e.message ?: e.javaClass.simpleName
        return when (VelumError.kindOf(e)) {
            VelumError.Kind.NETWORK -> app.getString(R.string.err_network, detail)
            VelumError.Kind.SERVER_REJECT -> app.getString(
                R.string.err_server_reject,
                (e as? VelumApi.HttpError)?.code?.toString() ?: detail
            )
            VelumError.Kind.SERVICE_BLOCKED -> app.getString(R.string.err_connect_closed)
            VelumError.Kind.KEYSTORE -> app.getString(R.string.err_keystore)
            VelumError.Kind.STORAGE -> app.getString(R.string.err_storage)
            VelumError.Kind.UNKNOWN -> app.getString(resId, detail)
        }
    }

    private companion object {
        const val TAG = "Velum"

        /** Batas menunggu handshake sebelum uji trace dijalankan. */
        const val HANDSHAKE_WAIT_MS = VelumConnectionContract.HANDSHAKE_WAIT_MS
        /** Validasi handshake saat connect memakai batas yang sama dengan uji otomatis. */
        const val CONNECT_HANDSHAKE_WAIT_MS = VelumConnectionContract.HANDSHAKE_WAIT_MS
        /**
         * Percobaan kedua menunggu lebih lama: tunnel baru saja dibangun ulang dengan
         * endpoint yang berbeda, jadi wajar bila handshake-nya butuh beberapa detik lagi.
         */
        const val HANDSHAKE_WAIT_RETRY_MS = 10000L
        /** Jeda ulangan bila hasil uji negatif padahal tunnel masih UP. */
        const val TEST_RETRY_MS = 1500L
        const val MAX_TEST_ATTEMPTS = 2
    }
}

/**
 * Registrasi dengan satu ulangan berjeda dan batas waktu total (N-02).
 *
 * Dipisahkan dari [VelumController] agar keputusan waktunya dapat diuji di JVM: `nowMs`
 * dan `sleepMs` diinjeksi, sedangkan produksi memakai jam monoton dan `Thread.sleep`.
 *
 * Aturan yang dijaga:
 * - ulangan HANYA untuk kegagalan jaringan (penolakan server tidak diulang),
 * - pembatalan diperiksa sebelum percobaan, selama jeda, dan sebelum ulangan,
 * - total waktu tidak pernah melampaui [BUDGET_MS].
 */
internal object VelumRegistrationRetry {
    private const val TAG = "Velum"
    const val BUDGET_MS = VelumApi.REQUEST_BUDGET_MS
    private const val RETRY_DELAY_MS = 1500L
    /** Jeda diperiksa bertahap supaya pembatalan tidak menunggu satu `sleep` penuh. */
    private const val POLL_MS = 200L

    fun run(
        cancelled: () -> Boolean,
        register: (remainingMs: Long) -> Unit,
        nowMs: () -> Long = { SystemClock.elapsedRealtime() },
        sleepMs: (Long) -> Unit = { Thread.sleep(it) }
    ) {
        if (cancelled()) throw VelumApi.CancelledException()
        val deadlineMs = nowMs() + BUDGET_MS
        try {
            register(sisaAnggaran(deadlineMs, nowMs))
            return
        } catch (first: Exception) {
            // Pembatalan bukan kegagalan jaringan: jangan diulang, dan jangan dilaporkan
            // sebagai galat registrasi oleh pemanggil.
            if (first is VelumApi.CancelledException) throw first
            if (cancelled()) throw VelumApi.CancelledException()
            if (VelumError.kindOf(first) != VelumError.Kind.NETWORK) throw first
            VelumLog.i(TAG, "registrasi gagal, mengulang sekali setelah jeda", first)
        }
        // Jeda dipecah menjadi potongan pendek supaya pembatalan tidak menunggu satu
        // `sleep` penuh (dulu 1,5 detik penuh tanpa pemeriksaan apa pun).
        val retryAtMs = minOf(deadlineMs, nowMs() + RETRY_DELAY_MS)
        while (true) {
            if (cancelled()) throw VelumApi.CancelledException()
            val leftMs = retryAtMs - nowMs()
            if (leftMs <= 0L) break
            sleepMs(minOf(leftMs, POLL_MS))
        }
        if (cancelled()) throw VelumApi.CancelledException()
        register(sisaAnggaran(deadlineMs, nowMs))
    }

    /** Sisa anggaran untuk satu percobaan; melempar bila sudah habis. */
    private fun sisaAnggaran(deadlineMs: Long, nowMs: () -> Long): Long {
        val leftMs = deadlineMs - nowMs()
        if (leftMs <= 0L) throw IOException("anggaran waktu registrasi habis")
        return leftMs
    }
}
