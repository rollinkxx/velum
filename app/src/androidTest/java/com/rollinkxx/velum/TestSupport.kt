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
            if (VelumTunnel.state != Tunnel.State.UP) {
                scenario.onActivity { it.findViewById<Button>(R.id.toggle).performClick() }
            }
            val up = waitFor(90_000) { VelumTunnel.state == Tunnel.State.UP }
            // WireGuard may resume an existing session without a new handshake after
            // a quick down/up. A non-zero handshake on the current tunnel is the
            // evidence that the data path is ready.
            val handshake = up && waitFor(120_000) {
                (VelumTunnel.traffic(
                    InstrumentationRegistry.getInstrumentation().targetContext
                )?.latestHandshakeMs ?: 0L) > 0L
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

    /** Only the leak-emulator workflow sets this runner argument. */
    fun isLeakRun(): Boolean =
        InstrumentationRegistry.getArguments().getString("velumLeak") == "true"

    private fun startDpcCommand(action: String, targetContext: Context?, nonce: String) {
        val testPackage = InstrumentationRegistry.getInstrumentation().context.packageName
        val command = buildString {
            append("am broadcast --user 0 -n ")
            append(testPackage)
            append("/com.rollinkxx.velum.VelumTestDeviceAdminReceiver -a ")
            append(action)
            append(" --es ")
            append(VelumTestDeviceAdminReceiver.EXTRA_NONCE)
            append(" ")
            append(nonce)
            if (targetContext != null) {
                append(" --es ")
                append(VelumTestDeviceAdminReceiver.EXTRA_VPN_PACKAGE)
                append(" ")
                append(targetContext.packageName)
            }
        }
        val output = shell(command)
        Log.i("VelumLeakTest", "DPC_CMD[$nonce]=" + output.trim().replace('\n', ' '))
    }

    private fun awaitDpcLog(marker: String, timeoutMs: Long): String? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val log = shell("logcat -d -s ${VelumTestDeviceAdminReceiver.TAG}:I")
            val line = log.lineSequence().lastOrNull { it.contains(marker) }
            if (line != null) return line.substringAfter("=").trim()
            Thread.sleep(100)
        }
        return null
    }

    /**
     * The androidTest APK is provisioned as Device Owner by the leak-emulator script
     * before instrumentation. Its service runs under that APK's UID, so the DPC call
     * is not attributed to the app-under-test UID.
     */
    fun configureAlwaysOnLockdown(targetContext: Context): Boolean {
        val nonce = "cfg-" + System.nanoTime()
        startDpcCommand(VelumTestDeviceAdminReceiver.ACTION_CONFIGURE_LOCKDOWN, targetContext, nonce)
        val configured = awaitDpcLog("LOCKDOWN_CONFIGURED[$nonce]=", 20_000) == "true"
        Log.i("VelumLeakTest", "DPC_CONFIGURE_RESULT=$configured")
        return configured
    }

    fun clearAlwaysOnLockdown(context: Context) {
        val nonce = "clr-" + System.nanoTime()
        runCatching {
            startDpcCommand(VelumTestDeviceAdminReceiver.ACTION_CLEAR_LOCKDOWN, null, nonce)
            val cleared = awaitDpcLog("LOCKDOWN_CLEARED[$nonce]=", 10_000) == "true"
            Log.i("VelumLeakTest", "DPC_CLEAR_RESULT=$cleared")
        }
        runCatching { shell("settings delete secure always_on_vpn_app") }
        runCatching { shell("settings put secure always_on_vpn_lockdown 0") }
        val vpnServiceComponent =
            context.packageName + "/com.wireguard.android.backend.GoBackend\$VpnService"
        runCatching { shell("pm enable --user 0 '$vpnServiceComponent'") }
    }

    fun probeFromTestUid(nonce: String): String {
        startDpcCommand(VelumTestDeviceAdminReceiver.ACTION_PROBE_NETWORK, null, nonce)
        return awaitDpcLog("LOCKDOWN_PROBE[$nonce]=", 20_000) ?: "NO_RESULT"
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
