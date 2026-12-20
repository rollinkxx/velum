package com.rollinkxx.velum

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.wireguard.android.backend.Tunnel
import java.util.concurrent.Executors

/**
 * Layar Pengaturan Velum: pintasan ke pengaturan VPN sistem dan satu-satunya tempat
 * menyalakan split tunnel. Dashboard membuka layar ini lewat tombol "Pengaturan" yang
 * sudah ada; tidak ada tombol atau menu baru di dashboard.
 *
 * Split tunnel default OFF dan hanya berlaku setelah pengguna menyalakan sakelar di
 * sini. Daftar aplikasi lama yang berasal dari versi tanpa UI ditampilkan sebagai
 * catatan karantina, bukan diterapkan diam-diam.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var toggle: SwitchCompat
    private lateinit var statusView: TextView
    private lateinit var quarantineView: TextView

    /** Menyambungkan ulang tunnel setelah pilihan berubah; blocking, jadi bukan main thread. */
    private val worker = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        VelumInsets.applySystemBars(findViewById(R.id.root))

        prefs = try {
            prefsFor(this)
        } catch (_: KeystoreUnavailableException) {
            Toast.makeText(this, R.string.err_keystore_title, Toast.LENGTH_LONG).show()
            finish()
            return
        } catch (_: StorageException) {
            Toast.makeText(this, R.string.err_storage_title, Toast.LENGTH_LONG).show()
            finish()
            return
        }

        toggle = findViewById(R.id.splitTunnelToggle)
        statusView = findViewById(R.id.splitTunnelStatus)
        quarantineView = findViewById(R.id.splitTunnelQuarantine)

        findViewById<LinearLayout>(R.id.vpnSettingsRow).setOnClickListener { openVpnSettings() }
        findViewById<LinearLayout>(R.id.manageAppsRow).setOnClickListener {
            startActivity(Intent(this, AppExclusionActivity::class.java))
        }

        // Pasang status dulu, baru listener: pemulihan rotasi tidak boleh dianggap
        // sebagai perubahan pengguna yang memicu restart tunnel.
        toggle.isChecked = prefs.splitTunnelEnabled
        toggle.setOnCheckedChangeListener { _, checked ->
            if (prefs.splitTunnelEnabled == checked) return@setOnCheckedChangeListener
            prefs.splitTunnelEnabled = checked
            refreshSplitTunnel()
            restartIfConnected()
        }
        refreshSplitTunnel()
    }

    override fun onResume() {
        super.onResume()
        if (::prefs.isInitialized) refreshSplitTunnel()
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    private fun refreshSplitTunnel() {
        val stored = prefs.excludedApps
        val enabled = prefs.splitTunnelEnabled
        statusView.text = when {
            enabled && stored.isEmpty() -> getString(R.string.split_tunnel_status_on_empty)
            enabled -> getString(R.string.split_tunnel_status_count, stored.size)
            stored.isNotEmpty() -> getString(R.string.split_tunnel_status_off_count, stored.size)
            else -> getString(R.string.split_tunnel_status_none)
        }
        val quarantined = VelumSplitTunnel.quarantined(prefs.hasSplitTunnelChoice, stored)
        if (quarantined.isEmpty()) {
            quarantineView.visibility = View.GONE
        } else {
            quarantineView.text = getString(R.string.split_tunnel_quarantine_note, quarantined.size)
            quarantineView.visibility = View.VISIBLE
        }
    }

    /** Perubahan daftar/enabled hanya dibaca saat tunnel dibangun. */
    private fun restartIfConnected() {
        if (VelumTunnel.state != Tunnel.State.UP) return
        worker.execute {
            try {
                VelumTunnel.restart(applicationContext, prefs) { prefs.wasUp }
            } catch (e: Exception) {
                VelumLog.w(TAG, "gagal menerapkan split tunnel", e)
            }
        }
    }

    /**
     * Pintasan lama dipertahankan: `ACTION_VPN_SETTINGS` lalu `ACTION_SETTINGS`.
     * Bila keduanya tidak tersedia, pengguna diberi tahu alih-alih layar diam.
     */
    private fun openVpnSettings() {
        val opened = runCatching {
            startActivity(Intent(android.provider.Settings.ACTION_VPN_SETTINGS))
        }.isSuccess
        if (opened) return
        val fallback = runCatching {
            startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
        }.isSuccess
        if (!fallback) Toast.makeText(this, R.string.err_no_settings, Toast.LENGTH_LONG).show()
    }

    companion object {
        private const val TAG = "Velum"

        /** Hook uji: Robolectric tidak dapat membuka EncryptedSharedPreferences. */
        @Volatile
        internal var prefsOverride: Prefs? = null

        internal fun prefsFor(context: Context): Prefs = prefsOverride ?: Prefs.of(context)
    }
}
