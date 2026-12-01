package com.rollinkxx.velum

import android.content.Context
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

    fun waitFor(timeoutMs: Long = 5_000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(50)
        }
        return condition()
    }
}
