package com.rollinkxx.velum

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Device Owner on the disposable emulator. Custom broadcasts run in the androidTest
 * APK process (its own UID), not in the app-under-test process, so DPM calls and
 * network probes are not attributed to the VPN app UID.
 */
class VelumTestDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (!action.startsWith(ACTION_PREFIX)) return
        val nonce = intent.getStringExtra(EXTRA_NONCE).orEmpty().ifBlank { "missing" }
        val pending = goAsync()
        Thread({
            try {
                when (action) {
                    ACTION_CONFIGURE_LOCKDOWN -> {
                        val vpnPackage = intent.getStringExtra(EXTRA_VPN_PACKAGE)
                        require(!vpnPackage.isNullOrBlank()) { "VPN package missing" }
                        val manager = context.getSystemService(DevicePolicyManager::class.java)
                        val admin = ComponentName(context, VelumTestDeviceAdminReceiver::class.java)
                        manager.setAlwaysOnVpnPackage(admin, vpnPackage, true)
                        Log.i(TAG, "LOCKDOWN_CONFIGURED[$nonce]=true")
                    }
                    ACTION_CLEAR_LOCKDOWN -> {
                        val manager = context.getSystemService(DevicePolicyManager::class.java)
                        val admin = ComponentName(context, VelumTestDeviceAdminReceiver::class.java)
                        manager.setAlwaysOnVpnPackage(admin, null, false)
                        Log.i(TAG, "LOCKDOWN_CLEARED[$nonce]=true")
                    }
                    ACTION_PROBE_NETWORK -> {
                        val result = try {
                            Socket().use { socket -> socket.connect(InetSocketAddress("1.1.1.1", 443), 5_000) }
                            "CONNECTED"
                        } catch (error: Exception) {
                            "BLOCKED:" + error.javaClass.simpleName
                        }
                        Log.i(TAG, "LOCKDOWN_PROBE[$nonce]=$result")
                    }
                }
            } catch (error: Exception) {
                Log.e(TAG, "SERVICE_ERROR[$nonce]=" + error.javaClass.simpleName, error)
            } finally {
                pending.finish()
            }
        }, "velum-test-dpc").apply { isDaemon = true }.start()
    }

    companion object {
        const val TAG = "VelumTestDpc"
        private const val ACTION_PREFIX = "com.rollinkxx.velum.TEST_"
        const val ACTION_CONFIGURE_LOCKDOWN = ACTION_PREFIX + "CONFIGURE_LOCKDOWN"
        const val ACTION_CLEAR_LOCKDOWN = ACTION_PREFIX + "CLEAR_LOCKDOWN"
        const val ACTION_PROBE_NETWORK = ACTION_PREFIX + "PROBE_NETWORK"
        const val EXTRA_VPN_PACKAGE = "vpnPackage"
        const val EXTRA_NONCE = "nonce"
    }
}
