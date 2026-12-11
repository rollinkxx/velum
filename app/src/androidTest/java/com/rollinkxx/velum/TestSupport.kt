package com.rollinkxx.velum

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.wireguard.android.backend.Tunnel
import java.net.InetSocketAddress
import java.net.Socket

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
        val setOutput = shell("appops set $pkg ACTIVATE_VPN allow")
        val getOutput = shell("appops get $pkg ACTIVATE_VPN")
        !setOutput.contains("Error", ignoreCase = true) &&
            getOutput.contains("allow", ignoreCase = true)
    } catch (_: Exception) {
        false
    }

    fun shell(command: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    fun networkProbe(): String = try {
        Socket().use { it.connect(InetSocketAddress("1.1.1.1", 443), 5_000) }
        "CONNECTED"
    } catch (error: Exception) {
        "BLOCKED:" + error.javaClass.simpleName
    }

    fun connectWithUi(scenario: ActivityScenario<MainActivity>) {
        Log.i("VelumLeakTest", "STEP=connect_ui_start")
        repeat(2) { attempt ->
            val baselineHandshake = VelumTunnel.traffic(
                InstrumentationRegistry.getInstrumentation().targetContext
            )?.latestHandshakeMs ?: 0L
            if (VelumTunnel.state != Tunnel.State.UP) {
                scenario.onActivity { it.findViewById<Button>(R.id.toggle).performClick() }
            }
            val up = waitFor(90_000) { VelumTunnel.state == Tunnel.State.UP }
            val handshake = up && waitFor(120_000) {
                val now = VelumTunnel.traffic(
                    InstrumentationRegistry.getInstrumentation().targetContext
                )?.latestHandshakeMs ?: 0L
                now > 0L && now != baselineHandshake
            }
            if (up && handshake) {
                Log.i("VelumLeakTest", "STEP=handshake_complete")
                return
            }
            Log.w("VelumLeakTest", "STEP=handshake_retry attempt=${attempt + 1} up=$up")
            if (VelumTunnel.state == Tunnel.State.UP) {
                scenario.onActivity { it.findViewById<Button>(R.id.toggle).performClick() }
                waitFor(30_000) { VelumTunnel.state == Tunnel.State.DOWN }
            }
        }
        throw AssertionError("WireGuard handshake did not complete after 2 attempts")
    }

    fun clearAlwaysOnLockdown(context: Context) {
        runCatching { shell("settings delete secure always_on_vpn_app") }
        runCatching { shell("settings put secure always_on_vpn_lockdown 0") }
        val vpnServiceComponent =
            context.packageName + "/com.wireguard.android.backend.GoBackend\$VpnService"
        runCatching { shell("pm enable --user 0 '$vpnServiceComponent'") }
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
