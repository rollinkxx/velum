package com.rollinkxx.velum

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File
import java.io.IOException

/**
 * Penyimpanan data registrasi. **Hanya** terenkripsi (AndroidX Security + Tink);
 * data era polos (berkas lama) dimigrasi sekali.
 *
 * Tidak ada fallback ke berkas polos: kunci privat dan token tidak boleh pernah
 * tertulis tanpa enkripsi. Bila keystore perangkat gagal dibuka, [open] melempar
 * [KeystoreUnavailableException] dan UI meminta pengguna menyalakan ulang perangkat
 * lalu mendaftar ulang.
 */
class Prefs private constructor(private val sp: SharedPreferences) {
    constructor(context: Context) : this(open(context.applicationContext))

    /** Kandidat endpoint hanya untuk satu verifikasi handshake; tidak pernah dipersist. */
    @Volatile
    internal var pendingEndpoint: String? = null

    var privateKey: String?
        get() = sp.getString(K_PRIV, null)
        set(v) = sp.edit().putString(K_PRIV, v).apply()

    var deviceId: String?
        get() = sp.getString(K_ID, null)
        set(v) = sp.edit().putString(K_ID, v).apply()

    var token: String?
        get() = sp.getString(K_TOKEN, null)
        set(v) = sp.edit().putString(K_TOKEN, v).apply()

    var addressV4: String?
        get() = sp.getString(K_V4, null)
        set(v) = sp.edit().putString(K_V4, v).apply()

    var addressV6: String?
        get() = sp.getString(K_V6, null)
        set(v) = sp.edit().putString(K_V6, v).apply()

    var peerPublicKey: String?
        get() = sp.getString(K_PEER, null)
        set(v) = sp.edit().putString(K_PEER, v).apply()

    var endpoint: String?
        get() = sp.getString(K_ENDPOINT, null)
        set(v) = sp.edit().putString(K_ENDPOINT, v).apply()

    /**
     * Endpoint pilihan pengguna ("host:port"), diisi lewat layar utama.
     *
     * Bila diisi, ia MENGATASI seluruh pemilihan otomatis: proba dilewati dan
     * speed/working endpoint tidak lagi dipakai membangun tunnel. Dipertahankan oleh
     * [clear] — ia pilihan milik pengguna, sama seperti [excludedApps], bukan milik
     * registrasi.
     */
    var manualEndpoint: String?
        get() = sp.getString(K_MANUAL_EP, null)
        set(v) = sp.edit().putString(K_MANUAL_EP, v).apply()

    /** Kandidat anycast hasil DoH terakhir (dipisah koma); null/kosong = daftar statis. */
    var dohCandidates: String?
        get() = sp.getString(K_DOH_EP, null)
        set(v) = sp.edit().putString(K_DOH_EP, v).apply()

    /** Kapan kandidat DoH terakhir diambil (epoch ms); basi setelah 24 jam. */
    var dohCandidatesAt: Long
        get() = sp.getLong(K_DOH_AT, 0L)
        set(v) = sp.edit().putLong(K_DOH_AT, v).apply()

    /** Endpoint tercepat hasil proba (null = pakai endpoint registrasi). */
    var speedEndpoint: String?
        get() = sp.getString(K_SPEED_EP, null)
        set(v) = sp.edit().putString(K_SPEED_EP, v).apply()

    /** Waktu proba terakhir (epoch ms); basi setelah 1 jam. */
    var speedEndpointAt: Long
        get() = sp.getLong(K_SPEED_AT, 0L)
        set(v) = sp.edit().putLong(K_SPEED_AT, v).apply()

    /**
     * Endpoint yang **terbukti** menghasilkan handshake di perangkat ini.
     *
     * Berbeda dari [speedEndpoint] yang hanya perkiraan urutan RTT, nilai ini bukti nyata;
     * karena itu diutamakan (bukti > perkiraan). Dikosongkan oleh [EndpointProbe.rotate]
     * ketika endpoint tersebut justru gagal handshake.
     */
    var workingEndpoint: String?
        get() = sp.getString(K_WORKING_EP, null)
        set(v) = sp.edit().putString(K_WORKING_EP, v).apply()

    /** Hasil uji trace terakhir (`null` = belum pernah diuji). Bertahan lintas restart. */
    var lastTest: VelumTestResult?
        get() = VelumTestResult.decode(sp.getString(K_LAST_TEST, null))
        set(v) = sp.edit().putString(K_LAST_TEST, v?.encode()).apply()

    /**
     * Endpoint efektif: pilihan **manual** pengguna, lalu yang terbukti bekerja, lalu
     * hasil proba, lalu endpoint registrasi. Manual didahulukan karena ia satu-satunya
     * nilai yang dipilih langsung oleh pengguna.
     */
    val effectiveEndpoint: String?
        get() = VelumProbePolicy.effectiveEndpoint(
            manual = manualEndpoint,
            pending = pendingEndpoint,
            working = workingEndpoint,
            speed = speedEndpoint,
            registration = endpoint
        )

    /** Paket aplikasi yang dikecualikan dari tunnel (split tunneling). */
    var excludedApps: Set<String>
        get() = sp.getStringSet(K_EXCLUDED, null)?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet(K_EXCLUDED, v).apply()

    /**
     * Tema aplikasi yang dipilih pengguna. Default [AppTheme.DEFAULT] (Hardware
     * Console 3D) untuk instalasi baru dan instalasi lama yang belum pernah memilih.
     * Nilai tak dikenal (mis. sisa versi lain) juga jatuh ke default yang sama.
     */
    var theme: AppTheme
        get() = AppTheme.fromKey(sp.getString(K_THEME, null))
        set(v) = sp.edit().putString(K_THEME, v.key).apply()

    /**
     * Apakah split tunnel boleh diterapkan. Default **OFF**: daftar [excludedApps]
     * yang tersimpan tidak pernah membuat aplikasi melewati tunnel tanpa persetujuan
     * pengguna di UI baru.
     */
    var splitTunnelEnabled: Boolean
        get() = sp.getBoolean(K_SPLIT_ENABLED, false)
        set(v) = sp.edit().putBoolean(K_SPLIT_ENABLED, v).apply()

    /**
     * Apakah pengguna pernah membuat pilihan split tunnel secara eksplisit
     * (menyalakan/mematikan sakelar). Data [excludedApps] lama dari versi tanpa UI
     * dianggap **karantina** selama flag ini belum pernah ditulis.
     */
    val hasSplitTunnelChoice: Boolean
        get() = sp.contains(K_SPLIT_ENABLED)

    /** Memo: akun terkonfirmasi memakai flag WARP penuh (set oleh registrasi/ensure). */
    var warpEnabled: Boolean
        get() = sp.getBoolean(K_WARP, false)
        set(v) = sp.edit().putBoolean(K_WARP, v).apply()

    /** Memo: terakhir kali tunnel memang UP (untuk sambung ulang saat boot). */
    var wasUp: Boolean
        get() = sp.getBoolean(K_WAS_UP, false)
        set(v) = sp.edit().putBoolean(K_WAS_UP, v).apply()

    /**
     * Menetapkan memo lifecycle secara durabel. Nilai ini menentukan apakah boot/recovery
     * boleh menghidupkan VPN setelah proses mati, sehingga `apply()` tidak cukup untuk
     * jalur pembatalan atau keberhasilan koneksi.
     */
    @SuppressLint("ApplySharedPref")
    fun setWasUpDurable(value: Boolean): Boolean =
        sp.edit().putBoolean(K_WAS_UP, value).commit()

    /** Registrasi dianggap lengkap bila semua bidang inti tersedia. */
    val isRegistered: Boolean
        get() = !privateKey.isNullOrEmpty() && !addressV4.isNullOrEmpty() &&
            !peerPublicKey.isNullOrEmpty() && !endpoint.isNullOrEmpty()

    /**
     * Menulis seluruh hasil registrasi dalam SATU transaksi.
     *
     * Sebelumnya ketujuh bidang ditulis satu per satu lewat `apply()`. Proses yang mati di
     * tengah penulisan meninggalkan campuran kunci privat BARU dengan endpoint/peer LAMA,
     * sementara [isRegistered] tetap `true` karena semua bidang terisi — akibatnya
     * handshake gagal terus-menerus tanpa pesan yang menunjuk penyebabnya, dan satu-satunya
     * jalan keluar adalah pengguna menemukan tombol "Daftar ulang" sendiri.
     *
     * `commit()` dipakai sengaja (bukan `apply()`): SharedPreferences menulis ke berkas
     * sementara lalu mengganti namanya, sehingga satu `commit` bersifat atomik terhadap
     * proses yang mati — seluruh bidang masuk, atau tidak sama sekali.
     */
    @SuppressLint("ApplySharedPref")
    @Throws(IOException::class)
    fun saveRegistration(r: VelumRegistration.Result, privateKeyBase64: String) {
        val committed = sp.edit()
            .putString(K_PRIV, privateKeyBase64)
            .putString(K_ID, r.id)
            .putString(K_TOKEN, r.token)
            .putString(K_V4, r.addressV4)
            // null di sini menghapus kunci lama: alamat IPv6 sesi sebelumnya tidak boleh
            // tertinggal menempel pada kunci yang baru.
            .putString(K_V6, r.addressV6)
            .putString(K_PEER, r.peerPublicKey)
            .putString(K_ENDPOINT, r.endpoint)
            .putBoolean(K_WARP, true) // body registrasi memang meminta warp_enabled
            .commit()
        if (!committed || privateKey != privateKeyBase64 || deviceId != r.id || token != r.token ||
            addressV4 != r.addressV4 || addressV6 != r.addressV6 ||
            peerPublicKey != r.peerPublicKey || endpoint != r.endpoint
        ) {
            throw StorageException("registrasi tidak dapat disimpan")
        }
    }

    /**
     * Membersihkan data registrasi.
     *
     * Beberapa hal sengaja DIPERTAHANKAN karena semuanya bukan bagian dari registrasi:
     * - [wasUp]: niat pengguna untuk tersambung saat boot;
     * - [excludedApps] dan [splitTunnelEnabled]: pilihan split tunneling milik pengguna.
     *   Sebelumnya daftar pengecualian ikut terhapus, sehingga menekan "Daftar ulang"
     *   diam-diam menghapus daftar yang sudah disusun pengguna — dan dialog konfirmasinya
     *   tidak mengatakan itu. Flag enabled ikut dipertahankan agar daftar yang sudah
     *   dikonfirmasi tidak tiba-tiba berhenti berlaku setelah pendaftaran ulang.
     *
     * Semuanya ditulis dalam SATU transaksi (`clear()` + seluruh `put` + `commit()`), bukan
     * beberapa tulisan terpisah seperti sebelumnya: proses yang mati di antara `clear()`
     * dan penulisan ulang akan menghapus niat dan pengecualian pengguna — persis kelas
     * kegagalan yang [saveRegistration] tutup dengan `commit()`.
     *
     * [manualEndpoint] juga dipertahankan: ia disusun pengguna sama seperti daftar
     * pengecualian, dan menghapusnya diam-diam akan membuat proba otomatis berjalan lagi
     * padahal pengguna pernah dengan sengaja mematikannya.
     */
    @SuppressLint("ApplySharedPref")
    @Throws(IOException::class)
    fun clear() {
        val keepUp = wasUp
        val keepExcluded = excludedApps
        val keepSplitTunnel = if (hasSplitTunnelChoice) splitTunnelEnabled else null
        val keepManual = manualEndpoint
        // Tema adalah pilihan tampilan pengguna, bukan bagian registrasi: daftar ulang
        // tidak boleh mengembalikannya ke default diam-diam.
        val keepTheme = sp.getString(K_THEME, null)
        val ed = sp.edit().clear()
        if (keepUp) ed.putBoolean(K_WAS_UP, true)
        if (keepExcluded.isNotEmpty()) ed.putStringSet(K_EXCLUDED, keepExcluded)
        if (keepSplitTunnel != null) ed.putBoolean(K_SPLIT_ENABLED, keepSplitTunnel)
        if (keepManual != null) ed.putString(K_MANUAL_EP, keepManual)
        if (keepTheme != null) ed.putString(K_THEME, keepTheme)
        pendingEndpoint = null
        if (!ed.commit()) throw StorageException("penyimpanan lokal tidak dapat dibersihkan")
    }

    /**
     * Menghapus SELURUH state lokal, termasuk `wasUp`, endpoint manual, dan daftar
     * pengecualian.
     *
     * Dipakai aksi "Setel ulang koneksi": sejak v1.0.0 tidak ada lagi UI endpoint
     * manual/pengecualian, sehingga state lama yang macet harus dapat dibuang tanpa
     * meminta pengguna menghapus data aplikasi dari Settings.
     */
    @SuppressLint("ApplySharedPref")
    @Throws(IOException::class)
    fun clearAll() {
        pendingEndpoint = null
        if (!sp.edit().clear().commit()) {
            throw StorageException("penyimpanan lokal tidak dapat dibersihkan")
        }
    }

    companion object {
        @Volatile
        private var instance: Prefs? = null

        /**
         * Satu instance per proses. Membuka prefs terenkripsi itu mahal (baca + dekripsi
         * seluruh nilai untuk pengecekan migrasi), sehingga dipakai bersama oleh UI dan
         * [ReconnectMonitor].
         *
         * Melempar [KeystoreUnavailableException] bila keystore perangkat tidak bisa
         * dipakai — sengaja TIDAK menyimpan apa pun dalam keadaan itu (tidak ada
         * fallback polos), jadi instance yang gagal juga tidak di-cache: pemanggilan
         * berikutnya mencoba membuka lagi dari awal.
         */
        @Throws(IOException::class)
        fun of(context: Context): Prefs =
            instance ?: synchronized(this) {
                instance ?: Prefs(context.applicationContext).also { instance = it }
            }

        internal fun forTest(sp: SharedPreferences): Prefs = Prefs(sp)

        const val TAG = "Velum"
        const val FILE = "velum"
        const val LEGACY_FILE = "warp"
        const val K_PRIV = "private_key"
        const val K_ID = "device_id"
        const val K_TOKEN = "token"
        const val K_V4 = "addr_v4"
        const val K_V6 = "addr_v6"
        const val K_PEER = "peer_pub"
        const val K_ENDPOINT = "endpoint"
        const val K_SPEED_EP = "speed_ep"
        const val K_SPEED_AT = "speed_at"
        const val K_WORKING_EP = "working_ep"
        const val K_LAST_TEST = "last_test"
        const val K_WARP = "warp_enabled"
        const val K_WAS_UP = "was_up"
        const val K_EXCLUDED = "excluded_apps"
        const val K_SPLIT_ENABLED = "split_tunnel_enabled"
        const val K_MANUAL_EP = "manual_ep"
        const val K_DOH_EP = "doh_ep"
        const val K_DOH_AT = "doh_at"
        const val K_THEME = "app_theme"

        /** Membuka storage tanpa pernah menghapus data pada exception yang belum terklasifikasi. */
        @Throws(IOException::class)
        private fun open(ctx: Context): SharedPreferences {
            // Kegagalan membuka keystore dan kegagalan migrasi/IO adalah dua masalah
            // berbeda. Menyamakannya membuat pengguna disuruh "daftar ulang" untuk
            // disk penuh atau race sementara (FA-02).
            val encrypted = try {
                openEncrypted(ctx)
            } catch (e: Exception) {
                throw KeystoreUnavailableException(e)
            }
            try {
                PrefsMigration.run(ctx, encrypted)
            } catch (e: Exception) {
                throw StorageException("migrasi penyimpanan lama gagal", e)
            }
            return encrypted
        }

        private fun openEncrypted(ctx: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(ctx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                ctx,
                FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }

    }
}
