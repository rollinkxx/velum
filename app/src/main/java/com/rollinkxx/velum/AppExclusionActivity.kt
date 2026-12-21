package com.rollinkxx.velum

import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Memilih aplikasi yang **dikecualikan** dari tunnel (split tunneling): aplikasi
 * yang dicentang memakai jalur internet langsung, sisanya tetap lewat Velum.
 *
 * Tanpa RecyclerView: layar dibuka jarang dan daftarnya pendek, sehingga LinearLayout
 * menjaga APK tetap kecil. Pembacaan PackageManager (query + label + ikon) berjalan
 * di [worker] karena bisa membekukan main thread pada perangkat dengan banyak aplikasi.
 *
 * Yang bisa dibaca dibatasi `<queries>` intent MAIN/LAUNCHER di manifest, bukan
 * `QUERY_ALL_PACKAGES`.
 */
class AppExclusionActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var list: LinearLayout
    private lateinit var saveButton: Button
    private lateinit var quarantineView: TextView
    private lateinit var restartErrorView: TextView
    private lateinit var palette: ThemePalette
    private val boxes = LinkedHashMap<String, CheckBox>()

    private val worker = Executors.newSingleThreadExecutor()

    /** False selama daftar belum terpasang; tombol Simpan ditahan agar tidak menyimpan daftar kosong. */
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(ThemeController.styleRes(ThemeController.activeTheme(applicationContext)))
        super.onCreate(savedInstanceState)
        ThemeController.applySystemBars(this)
        palette = ThemePalette.of(this)
        setContentView(R.layout.activity_app_exclusion)
        VelumInsets.applySystemBars(findViewById(R.id.root))
        prefs = try {
            SettingsActivity.prefsFor(this)
        } catch (_: KeystoreUnavailableException) {
            Toast.makeText(this, R.string.err_keystore_title, Toast.LENGTH_LONG).show()
            finish()
            return
        } catch (_: StorageException) {
            Toast.makeText(this, R.string.err_storage_title, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        list = findViewById(R.id.appList)
        saveButton = findViewById(R.id.save)
        quarantineView = findViewById(R.id.quarantineNote)
        restartErrorView = findViewById(R.id.restartError)
        saveButton.isEnabled = false
        list.addView(emptyTextView(getString(R.string.excluded_loading)))
        showQuarantineNote()
        loadApps()

        saveButton.setOnClickListener { save() }
        findViewById<ImageButton>(R.id.back).setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun showQuarantineNote() {
        val quarantined = VelumSplitTunnel.quarantined(prefs.hasSplitTunnelChoice, prefs.excludedApps)
        quarantineView.visibility = if (quarantined.isEmpty()) View.GONE else View.VISIBLE
    }

    /**
     * Memuat aplikasi peluncur di latar. `loadLabel`/`loadIcon` adalah IPC ke
     * PackageManager; menjalankannya untuk semua aplikasi di main thread membuat
     * layar ini membeku pada perangkat dengan banyak aplikasi.
     */
    private fun loadApps() {
        val excluded = prefs.excludedApps
        worker.execute {
            val apps = runCatching { launcherApps() }.getOrDefault(emptyList())
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                list.removeAllViews()
                boxes.clear()
                if (apps.isEmpty()) {
                    list.addView(emptyTextView(getString(R.string.excluded_empty)))
                } else {
                    val (dikecualikan, lainnya) = apps.partition { it.packageName in excluded }
                    if (dikecualikan.isNotEmpty()) {
                        addSectionHeader(getString(R.string.excluded_section_on), true)
                        for (app in dikecualikan) addAppRow(app, excluded)
                        addSectionHeader(getString(R.string.excluded_section_off), false)
                        for (app in lainnya) addAppRow(app, excluded)
                    } else {
                        for (app in lainnya) addAppRow(app, excluded)
                    }
                }
                loaded = true
                saveButton.isEnabled = true
            }
        }
    }

    private fun emptyTextView(text: String): TextView = TextView(this).apply {
        setText(text)
        setTextColor(palette.muted)
        textSize = 13f
        setPadding(0, dp(12), 0, dp(12))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun addSectionHeader(text: String, accent: Boolean) {
        list.addView(TextView(this).apply {
            setText(text)
            setTextColor(if (accent) palette.accent else palette.muted)
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
            textSize = 12f
            setPadding(0, dp(18), 0, dp(4))
        })
    }

    private fun addAppRow(app: AppInfo, excluded: Set<String>) {
        val picked = app.packageName in excluded
        val box = CheckBox(this).apply {
            text = app.label
            isChecked = picked
            setTextColor(if (picked) palette.accent else palette.text)
            if (picked) setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
            setPadding(0, dp(12), 0, dp(12))
            contentDescription = app.label
        }
        app.icon?.let { icon ->
            val sized = icon.mutate()
            sized.setBounds(0, 0, dp(28), dp(28))
            box.setCompoundDrawablesRelative(sized, null, null, null)
            box.compoundDrawablePadding = dp(12)
        }
        boxes[app.packageName] = box
        list.addView(box)
    }

    /**
     * Simpan daftar. Bila split tunnel masih OFF, daftar hanya disimpan dan pengguna
     * diarahkan menyalakan sakelar di Pengaturan — tidak ada aktivasi diam-diam.
     * Bila sudah ON dan tunnel sedang naik, tunnel dibangun ulang agar berlaku.
     */
    private fun save() {
        if (!loaded) return
        persistAndApply(
            visible = boxes.keys,
            checked = boxes.filter { it.value.isChecked }.keys
        )
    }

    /**
     * Inti Simpan, dipisah agar dapat diuji tanpa memuat daftar aplikasi.
     *
     * Package visibility tidak selalu menampilkan semua package yang pernah disimpan.
     * Hanya package yang terlihat boleh diubah oleh checkbox; pilihan lama untuk
     * package tersembunyi dipertahankan agar tidak hilang diam-diam.
     */
    internal fun persistAndApply(visible: Set<String>, checked: Set<String>) {
        val before = prefs.excludedApps
        val after = VelumSplitTunnel.mergeSelection(
            before = before,
            visible = visible,
            checked = checked
        )
        prefs.excludedApps = after

        if (!prefs.splitTunnelEnabled) {
            Toast.makeText(this, R.string.excluded_saved_disabled, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (after == before || !SplitTunnelRestart.isTunnelUp()) {
            Toast.makeText(this, R.string.excluded_saved, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        hideRestartError()
        Toast.makeText(this, R.string.excluded_saved_restarting, Toast.LENGTH_SHORT).show()
        saveButton.isEnabled = false
        val app = applicationContext
        val submitted = SplitTunnelRestart.submit {
            val installed = SplitTunnelRestart.installed(app)
            val outcome = SplitTunnelRestart.apply(
                tunnelUp = SplitTunnelRestart.isTunnelUp(),
                before = VelumSplitTunnel.effective(true, before, installed),
                after = VelumSplitTunnel.effective(true, after, installed),
                restart = { SplitTunnelRestart.restart(app, prefs) },
                reconcile = { SplitTunnelRestart.reconcile(app) }
            )
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    // Activity sudah ditutup: pesan tetap harus sampai ke pengguna.
                    outcome.error?.let {
                        VelumLog.w(TAG, "gagal menyambungkan ulang setelah pengecualian disimpan", it)
                    }
                    SplitTunnelRestart.messageRes(outcome)?.let {
                        Toast.makeText(app, it, Toast.LENGTH_LONG).show()
                    }
                    return@runOnUiThread
                }
                onRestartOutcome(outcome)
            }
        }
        if (!submitted) {
            onRestartOutcome(SplitTunnelRestart.Outcome(SplitTunnelRestart.Status.FAILED))
        }
    }

    private fun onRestartOutcome(outcome: SplitTunnelRestart.Outcome) {
        val messageRes = SplitTunnelRestart.messageRes(outcome)
        if (messageRes != null) {
            outcome.error?.let {
                VelumLog.w(TAG, "gagal menyambungkan ulang setelah pengecualian disimpan", it)
            }
            restartErrorView.setText(messageRes)
            restartErrorView.visibility = View.VISIBLE
            saveButton.isEnabled = loaded
            return
        }
        Toast.makeText(this, R.string.excluded_saved, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun hideRestartError() {
        if (::restartErrorView.isInitialized) restartErrorView.visibility = View.GONE
    }

    /**
     * Worker ini hanya memuat daftar aplikasi; restart tunnel berjalan di
     * [VelumAsync.worker] sehingga `shutdown()` di sini tidak pernah memotong sambungan.
     */
    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    /** Aplikasi peluncur terurut; Velum sendiri tidak ditawarkan. */
    private fun launcherApps(): List<AppInfo> {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val resolved = pm.queryIntentActivities(intent, 0)
        return resolved
            .map {
                AppInfo(
                    packageName = it.activityInfo.packageName,
                    label = it.loadLabel(pm).toString(),
                    icon = runCatching { it.loadIcon(pm) }.getOrNull()
                )
            }
            .filter { it.packageName != packageName }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    private data class AppInfo(
        val packageName: String,
        val label: String,
        val icon: Drawable? = null
    )

    private companion object {
        const val TAG = "Velum"
    }
}
