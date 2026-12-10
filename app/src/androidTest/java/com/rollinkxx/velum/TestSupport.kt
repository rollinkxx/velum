package com.rollinkxx.velum

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry

/** Prasyarat bersama agar tes instrumentasi tidak saling mewarisi state. */
object TestSupport {
    fun resetAppState(context: Context) {
        val prefs = Prefs.of(context)
        prefs.clear()
        // clear() sengaja mempertahankan wasUp/bootRecord; tes butuh keadaan mati.
        prefs.wasUp = false
        prefs.writeBootRecord("")
        prefs.pendingEndpoint = null
    }

    /**
     * Memberi izin VPN lewat appops. Bila emulator menolak, pemanggil harus
     * menganggap tes tidak dapat dijalankan — bukan memalsukan hasil lulus.
     */
    fun grantVpnConsent(context: Context): Boolean = try {
        val pkg = context.packageName
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("appops set $pkg ACTIVATE_VPN allow")
            .close()
        true
    } catch (_: Exception) {
        false
    }

    /**
     * Android 13+ menampilkan dialog izin notifikasi dari `onCreate`. Dialog itu
     * membuat Activity PAUSED, sehingga `ActivityScenario.recreate()` tidak pernah
     * mencapai RESUMED. Beri izin lewat UiAutomation (fallback `pm grant`) dan
     * verifikasi hasilnya; jangan anggap berhasil hanya karena perintah tidak melempar.
     */
    fun grantNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return true
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        try {
            ui.grantRuntimePermission(context.packageName, permission)
        } catch (_: Exception) {
            try {
                ui.executeShellCommand("pm grant ${context.packageName} $permission").close()
            } catch (_: Exception) {
                // Biarkan pemeriksaan di bawah yang menentukan.
            }
        }
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    fun waitFor(timeoutMs: Long = 5_000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(50)
        }
        return condition()
    }
}
