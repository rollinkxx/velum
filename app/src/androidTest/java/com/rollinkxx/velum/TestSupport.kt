package com.rollinkxx.velum

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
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
     * Bersihkan policy/tunnel dari invocation sebelumnya. Tes AlwaysOn dan VpnRoute
     * berbagi emulator; jangan mulai dari lockdown atau VpnService yang masih hidup.
     * Mengembalikan false bila tunnel tidak bisa dimatikan, agar pemanggil gagal
     * dengan jelas alih-alih melanjutkan dengan state kotor.
     */
    fun resetVpnState(context: Context): Boolean {
        clearAlwaysOnLockdown(context)
        runCatching { VelumTunnel.cancelIntent(Prefs.of(context)) }
        runCatching { ReconnectMonitor.stop(context) }
        runCatching { VelumTunnel.down(context) }
        val down = waitFor(20_000) { VelumTunnel.state != Tunnel.State.UP }
        resetAppState(context)
        return down
    }

    /**
     * Hapus registrasi Cloudflare setelah tes, best-effort. Kegagalan jaringan,
     * server, atau penyimpanan tidak boleh menggagalkan tes; kredensial lokal tetap
     * dibersihkan oleh [VelumApi.unregister] setelah DELETE best-effort.
     */
    fun unregisterBestEffort(prefs: Prefs) {
        runCatching { VelumApi.unregister(prefs) }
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
        repeat(3) { attempt ->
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
            if (attempt < 2) {
                // RTT probe caches its winner for an hour. Retrying the same host
                // repeats the same failed handshake; rotate to a different candidate
                // before the next UI attempt. Coverage is unchanged: the next attempt
                // still has to complete a real WireGuard handshake.
                val prefs = Prefs.of(InstrumentationRegistry.getInstrumentation().targetContext)
                val failed = prefs.effectiveEndpoint
                val rotated = EndpointProbe.rotate(prefs, failed)
                Log.i(
                    "VelumLeakTest",
                    "STEP=endpoint_rotate failed=$failed rotated=$rotated next=${prefs.effectiveEndpoint}"
                )
            }
        }
        throw AssertionError("WireGuard handshake did not complete after 3 attempts")
    }

    /** Only the leak-emulator workflow sets this runner argument. */
    fun isLeakRun(): Boolean =
        InstrumentationRegistry.getArguments().getString("velumLeak") == "true"

    private fun startProbe(nonce: String) {
        val testPackage = InstrumentationRegistry.getInstrumentation().context.packageName
        val command = "am broadcast --user 0 -f 0x20 -n " +
            testPackage +
            "/com.rollinkxx.velum.VelumTestCommandReceiver -a " +
            VelumTestCommandReceiver.ACTION_PROBE_NETWORK +
            " --es " + VelumTestCommandReceiver.EXTRA_NONCE + " " + nonce
        val output = shell(command)
        Log.i("VelumLeakTest", "PROBE_CMD[$nonce]=" + output.trim().replace('\n', ' '))
    }

    private fun awaitDpcLog(marker: String, timeoutMs: Long): String? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val log = shell("logcat -d -s ${VelumTestCommandReceiver.TAG}:I")
            val line = log.lineSequence().lastOrNull { it.contains(marker) }
            if (line != null) return line.substringAfter("=").trim()
            Thread.sleep(100)
        }
        return null
    }

    /**
     * The debug app is provisioned as Device Owner by the leak-emulator script before
     * instrumentation. Instrumentation runs in that app's process, so the DPM call
     * is attributed to the owner UID. The probe runs in the androidTest APK UID and
     * is therefore subject to lockdown.
     */
    fun configureAlwaysOnLockdown(targetContext: Context): Boolean {
        val admin = ComponentName(targetContext, DebugDeviceAdminReceiver::class.java)
        val manager = targetContext.getSystemService(DevicePolicyManager::class.java)
        if (!manager.isDeviceOwnerApp(targetContext.packageName)) {
            Log.i("VelumLeakTest", "DPC_CONFIGURE_RESULT=false (not device owner)")
            return false
        }
        return try {
            manager.setAlwaysOnVpnPackage(admin, targetContext.packageName, true)
            Log.i("VelumLeakTest", "DPC_CONFIGURE_RESULT=true")
            true
        } catch (error: Exception) {
            Log.i("VelumLeakTest", "DPC_CONFIGURE_RESULT=false ("
                + error.javaClass.simpleName + ")")
            false
        }
    }

    fun clearAlwaysOnLockdown(context: Context) {
        val admin = ComponentName(context, DebugDeviceAdminReceiver::class.java)
        val manager = context.getSystemService(DevicePolicyManager::class.java)
        runCatching { manager.setAlwaysOnVpnPackage(admin, null, false) }
        runCatching { shell("settings delete secure always_on_vpn_app") }
        runCatching { shell("settings put secure always_on_vpn_lockdown 0") }
        val vpnServiceComponent =
            context.packageName + "/com.wireguard.android.backend.GoBackend\$VpnService"
        runCatching { shell("pm enable --user 0 '$vpnServiceComponent'") }
    }

    fun probeFromTestUid(nonce: String): String {
        startProbe(nonce)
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
