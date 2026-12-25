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
    private lateinit var errorView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(ThemeController.styleRes(ThemeController.activeTheme(applicationContext)))
        super.onCreate(savedInstanceState)
        ThemeController.applySystemBars(this)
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
        errorView = findViewById(R.id.splitTunnelError)

        findViewById<LinearLayout>(R.id.vpnSettingsRow).setOnClickListener { openVpnSettings() }
        findViewById<LinearLayout>(R.id.manageAppsRow).setOnClickListener {
            startActivity(Intent(this, AppExclusionActivity::class.java))
        }

        // Pasang status dulu, baru listener: pemulihan rotasi tidak boleh dianggap
        // sebagai perubahan pengguna yang memicu restart tunnel.
        toggle.isChecked = prefs.splitTunnelEnabled
        toggle.setOnCheckedChangeListener { _, checked ->
            if (prefs.splitTunnelEnabled == checked) return@setOnCheckedChangeListener
            val enabledBefore = prefs.splitTunnelEnabled
            val storedBefore = prefs.excludedApps
            prefs.splitTunnelEnabled = checked
            hideRestartError()
            refreshSplitTunnel()
            applySplitTunnelChange(enabledBefore, storedBefore)
        }
        refreshSplitTunnel()
    }

    override fun onResume() {
        super.onResume()
        if (::prefs.isInitialized) {
            hideRestartError()
            refreshSplitTunnel()
        }
    }

    private fun refreshSplitTunnel() {
        val stored = prefs.excludedApps
        val enabled = prefs.splitTunnelEnabled
        val connected = VelumTunnel.state == Tunnel.State.UP
        statusView.text = when {
            !enabled && stored.isEmpty() -> getString(R.string.split_tunnel_status_none)
            !enabled -> getString(R.string.split_tunnel_status_off_count, stored.size)
            stored.isEmpty() && connected -> getString(R.string.split_tunnel_status_on_empty)
            stored.isEmpty() -> getString(R.string.split_tunnel_status_on_empty_idle)
            connected -> getString(R.string.split_tunnel_status_count, stored.size)
            else -> getString(R.string.split_tunnel_status_count_idle, stored.size)
        }
        val quarantined = VelumSplitTunnel.quarantined(prefs.hasSplitTunnelChoice, stored)
        if (quarantined.isEmpty()) {
            quarantineView.visibility = View.GONE
        } else {
            quarantineView.text = getString(R.string.split_tunnel_quarantine_note, quarantined.size)
            quarantineView.visibility = View.VISIBLE
        }
    }

    /**
     * Perubahan daftar/enabled hanya dibaca saat tunnel dibangun. Restart dijalankan pada
     * worker proses (serial, tidak ikut mati saat Activity ditutup) dan hanya bila
     * pengecualian efektif benar-benar berubah. Setelah percobaan, state nyata dibaca
     * ulang; kegagalan tidak lagi senyap.
     */
    private fun applySplitTunnelChange(enabledBefore: Boolean, storedBefore: Set<String>) {
        val app = applicationContext
        val enabledAfter = prefs.splitTunnelEnabled
        val storedAfter = prefs.excludedApps
        val submitted = SplitTunnelRestart.submit {
            val installed = SplitTunnelRestart.installed(app)
            val outcome = SplitTunnelRestart.apply(
                tunnelUp = SplitTunnelRestart.isTunnelUp(),
                before = VelumSplitTunnel.effective(enabledBefore, storedBefore, installed),
                after = VelumSplitTunnel.effective(enabledAfter, storedAfter, installed),
                restart = { SplitTunnelRestart.restart(app, prefs) },
                reconcile = { SplitTunnelRestart.reconcile(app) }
            )
            runOnUiThread { if (!isFinishing && !isDestroyed) onSplitTunnelOutcome(outcome) }
        }
        if (!submitted) {
            onSplitTunnelOutcome(SplitTunnelRestart.Outcome(SplitTunnelRestart.Status.FAILED))
        }
    }

    private fun onSplitTunnelOutcome(outcome: SplitTunnelRestart.Outcome) {
        val messageRes = SplitTunnelRestart.messageRes(outcome)
        if (messageRes != null) {
            outcome.error?.let { VelumLog.w(TAG, "gagal menerapkan split tunnel", it) }
            errorView.setText(messageRes)
            errorView.visibility = View.VISIBLE
        } else {
            errorView.visibility = View.GONE
        }
        refreshSplitTunnel()
    }

    private fun hideRestartError() {
        if (::errorView.isInitialized) errorView.visibility = View.GONE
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
