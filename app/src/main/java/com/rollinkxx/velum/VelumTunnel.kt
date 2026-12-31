package com.rollinkxx.velum

import android.content.Context
import android.net.VpnService
import android.os.SystemClock
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Pengelola tunnel WARP berbasis WireGuard (GoBackend).
 * Singleton ringan: satu backend, satu tunnel, tanpa service tambahan —
 * VpnService milik library yang menjaga proses tetap hidup selama tersambung.
 *
 * **Kelas ini pemilik tunggal keadaan koneksi.** Dalam satu proses ada beberapa pelaku
 * yang bisa menyalakan atau mematikan tunnel — layar utama, ubin pengaturan cepat,
 * receiver boot, dan pemantau jaringan — dan masing-masing punya thread sendiri.
 * Karena itu:
 *
 * - [up], [down], dan [restart] memakai **satu kunci yang sama** (`@Synchronized` pada
 *   object ini). Tanpa itu, `down` dari satu pelaku bisa disela `up` dari pelaku lain
 *   dan tunnel hidup lagi setelah pengguna menekan Putuskan — untuk aplikasi VPN itu
 *   kebocoran niat pengguna, bukan sekadar kosmetik.
 * - [upSinceElapsedMs] dan notifikasi status diperbarui di sini, bukan di Activity:
 *   keduanya wajib mengikuti umur **tunnel** (proses), bukan umur **layar** (Activity).
 *
 * **Batas jaminan kunci itu (jangan dilebihkan):** `@Synchronized` hanya membuat
 * *transisi tunnel* tidak saling menyela. Ia TIDAK melindungi memo niat ([Prefs.wasUp])
 * maupun hidup/matinya [ReconnectMonitor], karena keduanya ditulis di luar kunci oleh
 * pelaku yang berbeda. Untuk itu ada [bumpIntent]/[intentStale] — lihat dokumentasinya.
 */
object VelumTunnel : Tunnel {
    init {
        VelumLog.installRing()
    }

    private const val TAG = "Velum"
    private const val NAME = "velum"
    private const val MTU = 1280
    internal const val DNS = "1.1.1.1, 1.0.0.1, 9.9.9.9, 149.112.112.112"
    private const val ALLOWED_IPS = "0.0.0.0/0, ::/0"

    @Volatile
    private var backend: GoBackend? = null

    /**
     * Context aplikasi, disimpan saat backend dibuat. Dipakai [updateNotification] yang
     * dipanggil dari thread backend — di sana tidak ada Context lain yang tersedia.
     */
    @Volatile
    private var appContext: Context? = null

    @Volatile
    var state: Tunnel.State = Tunnel.State.DOWN
        private set

    /**
     * Kapan tunnel terakhir naik, dalam basis [SystemClock.elapsedRealtime]; `0` bila turun.
     *
     * Sengaja disimpan di sini, bukan di Activity: layar dibuat ulang setiap rotasi, dan
     * durasi yang kembali ke `00:00` padahal koneksi tidak pernah putus adalah informasi
     * yang salah. `elapsedRealtime` dipakai (bukan jam dinding) karena tidak terpengaruh
     * perubahan waktu oleh pengguna atau operator.
     */
    @Volatile
    var upSinceElapsedMs: Long = 0L
        private set

    /**
     * Waktu naik yang sama dalam epoch milik backend (`latestHandshakeEpochMillis`).
     * Dipakai sebagai baseline uji trace agar handshake dari sesi sebelumnya tidak
     * dianggap bukti sesi ini. `0` bila tunnel turun.
     */
    @Volatile
    var upSinceEpochMs: Long = 0L
        private set

    /** Callback UI tunggal dengan compare-and-clear agar Activity lama tidak melepas pemilik baru. */
    private val listener = AtomicReference<((Tunnel.State) -> Unit)?>(null)

    fun setListener(callback: (Tunnel.State) -> Unit) {
        listener.set(callback)
    }

    fun clearListenerIf(callback: (Tunnel.State) -> Unit) {
        listener.compareAndSet(callback, null)
    }

    /** DOWN yang diminta aplikasi tidak boleh dianggap pencabutan eksternal oleh Settings. */
    private val expectedDownTransitions = ExpectedDownTransitions()
    private val stateLock = Any()

    /**
     * Generasi niat pengguna, milik **proses** — bukan milik satu layar atau satu pelaku.
     *
     * Kunci `@Synchronized` di kelas ini hanya menjamin *transisi tunnel* tidak saling
     * menyela. Ia tidak melindungi dua hal lain yang juga menentukan hasil akhir:
     * memo niat ([Prefs.wasUp]) dan hidup/matinya [ReconnectMonitor]. Keduanya ditulis
     * oleh beberapa pelaku yang tidak saling kenal — layar utama, ubin pengaturan cepat,
     * receiver boot/pembaruan — dan tanpa penanda urutan ada interleaving yang nyata:
     *
     * - pengguna menekan ubin untuk memutus (`wasUp = false`, monitor dimatikan) tepat
     *   saat `connect()` layar utama berada di ekor pekerjaannya → layar menulis
     *   `wasUp = true` dan menyalakan monitor lagi → tunnel yang baru dimatikan
     *   membangkitkan dirinya sendiri pada peristiwa jaringan berikutnya;
     * - pengguna menekan ubin untuk menyambung (proba endpoint ≤ 6 detik), berubah
     *   pikiran, lalu menekan Putuskan di aplikasi → `down()` layar selesai lebih dulu,
     *   kemudian `up()` ubin menuntaskan pekerjaannya → tunnel hidup lagi setelah
     *   diminta mati.
     *
     * Karena itu setiap pelaku menaikkan generasi ini SEBELUM mulai bekerja, menyimpan
     * angkanya, dan memeriksa [intentStale] sebelum menulis keadaan apa pun. Pelaku yang
     * lebih baru selalu menang; yang lebih tua berhenti tanpa menyentuh apa pun.
     */
    private val intentGen = AtomicInteger(0)

    /**
     * Arah niat terbaru: `true` = ingin tersambung, `false` = ingin terputus.
     * Dipakai pembersihan operasi basi: hanya boleh mematikan tunnel bila niat terbaru
     * memang OFF. Tanpa ini, percobaan `up()` basi bisa mematikan tunnel yang sedang
     * dibangun oleh `connect()` yang lebih baru.
     */
    private val desiredUpFlag = AtomicBoolean(false)

    /** Generasi niat saat ini, tanpa menaikkannya (dipakai pelaku yang tidak membawa niat baru). */
    val currentIntent: Int get() = intentGen.get()

    /** Arah niat terbaru; dibaca oleh guard pembersihan operasi basi. */
    val desiredUp: Boolean get() = desiredUpFlag.get()

    /** Menandai niat pengguna yang baru; kembalikan generasi yang harus dipegang pelaku. */
    fun bumpIntent(up: Boolean): Int {
        // Naikkan generasi lebih dulu: pembaca yang melihat generasi lama akan segera
        // menganggap dirinya basi, sehingga tidak menulis keadaan setelah niat baru.
        val gen = intentGen.incrementAndGet()
        desiredUpFlag.set(up)
        return gen
    }

    /** Niat sambung (kompatibel untuk pemanggil lama). */
    fun bumpIntent(): Int = bumpIntent(true)

    /** Sinkronkan arah niat dari memo proses tanpa menaikkan generasi. */
    fun syncDesiredUp(up: Boolean) {
        desiredUpFlag.set(up)
    }

    /** Apakah generasi [gen] sudah digantikan pelaku lain yang lebih baru. */
    fun intentStale(gen: Int): Boolean = intentGen.get() != gen

    /** Menetapkan memo UP hanya bila generasi pemanggil masih memegang intent terbaru. */
    @Synchronized
    fun markUpIfCurrent(prefs: Prefs, gen: Int): Boolean {
        if (intentGen.get() != gen) return false
        return prefs.setWasUpDurable(true)
    }

    /** Menghapus memo UP hanya bila pekerjaan ini masih pemilik intent. */
    @Synchronized
    fun clearUpIfCurrent(prefs: Prefs, gen: Int): Boolean {
        if (intentGen.get() != gen) return false
        return prefs.setWasUpDurable(false)
    }

    /** Hasil pembatalan: generasi baru dan apakah memo UP benar-benar tersimpan. */
    data class CancelResult(val gen: Int, val persisted: Boolean)

    /**
     * Membatalkan intent dan memo UP sebagai satu operasi terhadap koneksi lama.
     * Lambda commit dipisah agar kegagalan penyimpanan dapat diuji tanpa Android.
     */
    @Synchronized
    internal fun cancelIntent(commit: () -> Boolean): CancelResult {
        val gen = bumpIntent(false)
        return CancelResult(gen, commit())
    }

    /** Membatalkan intent dan memo UP; pemanggil wajib memeriksa [CancelResult.persisted]. */
    fun cancelIntent(prefs: Prefs): CancelResult =
        cancelIntent { prefs.setWasUpDurable(false) }

    override fun getName(): String = NAME

    override fun onStateChange(newState: Tunnel.State) {
        val previous: Tunnel.State
        val callback: ((Tunnel.State) -> Unit)?
        synchronized(stateLock) {
            previous = state
            state = newState
            if (newState == Tunnel.State.UP) {
                // Hanya diisi bila belum terisi: event UP berulang (mis. `refreshState`
                // membaca UP saat state lokal sudah UP) tidak boleh mereset durasi yang
                // sudah berjalan. Bounce down->up memang memulai sesi baru (ADR 003).
                if (upSinceElapsedMs == 0L) {
                    upSinceElapsedMs = SystemClock.elapsedRealtime()
                    upSinceEpochMs = System.currentTimeMillis()
                }
            } else {
                upSinceElapsedMs = 0L
                upSinceEpochMs = 0L
            }
            callback = listener.get()
        }
        // Fork GoBackend sudah mem-posting notifikasi foreground wajib. Bersihkan hanya
        // notifikasi status lama ID 42 agar upgrade dari versi sebelumnya tidak menyisakan
        // dua notifikasi VPN; jangan membuat notifikasi kedua di sini.
        appContext?.let(StatusNotifier::hide)
        callback?.invoke(newState)
        if (newState == Tunnel.State.UP) {
            appContext?.let { TunnelHealthMonitor.start(it) }
        } else {
            TunnelHealthMonitor.stop()
        }
        if (newState == Tunnel.State.DOWN) {
            val expected = expectedDownTransitions.consume()
            appContext?.let { ctx ->
                val cancelExternalDown = {
                    // GoBackend tidak menjatuhkan interface hanya karena jaringan putus;
                    // DOWN tak diminta saat sebelumnya UP berarti VpnService dihentikan dari
                    // sistem/Settings. Hormati tindakan itu dan batalkan niat pemulihan.
                    val cancel = runCatching { cancelIntent(Prefs.of(ctx)) }.getOrNull()
                    if (cancel != null && !cancel.persisted) {
                        VelumLog.w(TAG, "niat putus eksternal tidak dapat disimpan")
                    }
                    ReconnectMonitor.stop(ctx)
                }
                when (VelumRecoveryDecision.downAction(
                    expectedDown = expected,
                    previousUp = previous == Tunnel.State.UP,
                    appForeground = VelumApp.isForeground
                )) {
                    VelumRecoveryDecision.DownAction.NONE -> Unit
                    VelumRecoveryDecision.DownAction.CANCEL_INTENT -> cancelExternalDown()
                    VelumRecoveryDecision.DownAction.RECOVER -> {
                        // Izin VPN yang dicabut tidak boleh dilawan dengan reconnect.
                        val canRecover = runCatching { VpnService.prepare(ctx) == null }
                            .getOrDefault(false)
                        if (canRecover) {
                            ReconnectMonitor.recoverIfNeeded(
                                ctx,
                                VelumRecoveryDecision.Trigger.TUNNEL_DOWN
                            )
                        } else {
                            cancelExternalDown()
                        }
                    }
                }
            }
        }
    }

    private fun cancelExpectedDown() {
        expectedDownTransitions.cancel()
    }

    private fun backend(context: Context): GoBackend {
        appContext = context.applicationContext
        return backend ?: synchronized(this) {
            backend ?: GoBackend(context.applicationContext).also { backend = it }
        }
    }

    /**
     * Sinkronkan status dengan backend (mis. setelah proses dibuat ulang). Blocking.
     *
     * Sengaja TIDAK `@Synchronized`: `onStateChange` memanggil `ReconnectMonitor`, dan
     * `ReconnectMonitor.stop` pada gilirannya bisa memanggil kembali ke `VelumTunnel`.
     * Memegang monitor `VelumTunnel` di sini membentuk urutan kunci VT→RM dan RM→VT
     * (temuan `AUD-STAB-001`). State tetap dijaga `stateLock` di dalam `onStateChange`.
     */
    fun refreshState(context: Context): Tunnel.State {
        val s = backend(context).getState(this)
        // Jangan hanya menulis field `state`: proses baru harus menjalankan bookkeeping
        // lifecycle yang sama seperti callback backend (durasi, notifikasi, listener, dan
        // guard recovery). Tanpa ini backend bisa UP sementara sesi lokal tetap berdurasi 0
        // dan UI tidak pernah menerima transisi DOWN->UP.
        onStateChange(s)
        return s
    }

    /**
     * Menyalakan tunnel. Blocking; panggil dari thread latar.
     *
     * [shouldContinue] dievaluasi **di dalam kunci** (seluruh badan fungsi `@Synchronized`),
     * sama seperti [restart]. Pemeriksaan di luar kunci tidak cukup: operasi connect bisa
     * lolos pemeriksaan pembatalan, lalu `down()` pelaku lain memenangkan monitor dan
     * selesai lebih dulu, lalu `up()` yang sudah menunggu menyalakan tunnel kembali —
     * tunnel UP padahal pengguna meminta OFF, tanpa ada yang menurunkannya lagi (N-02).
     */
    @Synchronized
    @Throws(Exception::class)
    fun up(context: Context, prefs: Prefs, shouldContinue: () -> Boolean = { true }) {
        if (!shouldContinue()) return
        backend(context).setState(this, Tunnel.State.UP, buildConfig(context, prefs))
    }

    /** Mematikan tunnel. Blocking; panggil dari thread latar. */
    @Synchronized
    @Throws(Exception::class)
    fun down(context: Context) {
        expectedDownTransitions.expectIfUp(state == Tunnel.State.UP)
        try {
            backend(context).setState(this, Tunnel.State.DOWN, null)
        } catch (e: Exception) {
            cancelExpectedDown()
            throw e
        }
    }

    /**
     * Mematikan lalu menyalakan tunnel dengan konfigurasi terbaru, sebagai **satu operasi
     * atomik** terhadap pelaku lain.
     *
     * Dipakai saat memutar endpoint: pasangan `down` + `up` yang dipanggil terpisah bisa
     * disela `down` dari pelaku lain (mis. pengguna menekan Putuskan), sehingga tunnel
     * berakhir hidup padahal pengguna memintanya mati.
     *
     * Niat pengguna ([Prefs.wasUp]) dibaca ulang SETELAH `down` dan di dalam kunci:
     * bila ia memutus di tengah jalan, tunnel tidak dihidupkan lagi.
     */
    @Synchronized
    @Throws(Exception::class)
    fun restart(context: Context, prefs: Prefs, shouldContinue: () -> Boolean = { prefs.wasUp }) {
        val b = backend(context)
        expectedDownTransitions.expectIfUp(state == Tunnel.State.UP)
        try {
            b.setState(this, Tunnel.State.DOWN, null)
        } catch (e: Exception) {
            cancelExpectedDown()
            throw e
        }
        if (!shouldContinue()) return // intent baru membatalkan sebelum tunnel dihidupkan lagi
        b.setState(this, Tunnel.State.UP, buildConfig(context, prefs))
    }

    /** Hasil baca statistik transfer dari backend; null bila gagal. */
    class TrafficStats(val rxBytes: Long, val txBytes: Long, val latestHandshakeMs: Long)

    /**
     * Membaca statistik transfer (jumlah semua peer). Blocking ringan;
     * null bila backend gagal. Panggil dari thread latar.
     *
     * Sengaja TIDAK `@Synchronized`: dipanggil berulang dari [VelumController.awaitHandshake]
     * dan dari tiker UI, dan tidak boleh ikut mengantre di belakang `up()` yang lambat —
     * kalau mengantre, menunggu handshake justru bisa macet selama tunnel dibangun.
     */
    fun traffic(context: Context): TrafficStats? {
        return try {
            val stats = backend(context).getStatistics(this)
            var rx = 0L
            var tx = 0L
            var hs = 0L
            for (key in stats.peers()) {
                val p = stats.peer(key) ?: continue
                rx += p.rxBytes
                tx += p.txBytes
                if (p.latestHandshakeEpochMillis > hs) hs = p.latestHandshakeEpochMillis
            }
            TrafficStats(rx, tx, hs)
        } catch (e: Exception) {
            VelumLog.d(TAG, "statistik lalu lintas tidak terbaca", e)
            null
        }
    }

    private fun buildConfig(context: Context, prefs: Prefs): Config {
        // Gagal cepat dengan pesan jelas bila registrasi tidak lengkap; jangan pernah
        // menulis "null/32" atau alamat kosong ke konfigurasi WireGuard.
        val v4 = requireNotNull(prefs.addressV4) { "alamat IPv4 registrasi kosong" }
        val addresses = buildString {
            append(v4).append("/32")
            prefs.addressV6?.takeIf { it.isNotEmpty() }?.let { append(", ").append(it).append("/128") }
        }
        val ifaceBuilder = Interface.Builder()
            .parsePrivateKey(requireNotNull(prefs.privateKey))
            .parseAddresses(addresses)
            .parseDnsServers(DNS)
            .parseMtu(MTU.toString())
        val storedExcluded = prefs.excludedApps
        val splitTunnelEnabled = prefs.splitTunnelEnabled
        val excluded = VelumSplitTunnel.effective(splitTunnelEnabled, storedExcluded) { pkg ->
            runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.isSuccess
        }
        if (splitTunnelEnabled && excluded.size != storedExcluded.size) {
            // Paket yang sudah dicopot akan membuat addDisallowedApplication melempar
            // NameNotFoundException; bersihkan agar tunnel tidak gagal dibangun. Saat
            // split tunnel OFF, daftar tersimpan dibiarkan utuh (karantina) agar
            // pengguna masih bisa meninjaunya di UI.
            runCatching { prefs.excludedApps = excluded }
                .onFailure { VelumLog.w(TAG, "daftar pengecualian tidak dapat dibersihkan", it) }
            VelumLog.i(TAG, "paket pengecualian yang sudah tidak terpasang dibuang")
        }
        if (excluded.isNotEmpty()) ifaceBuilder.excludeApplications(excluded)
        val iface = ifaceBuilder.build()
        val peer = Peer.Builder()
            .parsePublicKey(requireNotNull(prefs.peerPublicKey))
            .parseAllowedIPs(ALLOWED_IPS)
            .parseEndpoint(prefs.effectiveEndpoint ?: VelumApi.DEFAULT_ENDPOINT)
            .parsePersistentKeepalive("25")
            .build()
        return Config.Builder().setInterface(iface).addPeer(peer).build()
    }
}
