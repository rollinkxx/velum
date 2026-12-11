package com.rollinkxx.velum

import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.os.IBinder
import android.util.Log
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Test APK process: it has a UID separate from the app under test, acts as the
 * Device Owner on the disposable emulator, and probes the network under lockdown.
 */
class VelumTestDeviceAdminService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action.orEmpty()
        val nonce = intent?.getStringExtra(EXTRA_NONCE).orEmpty().ifBlank { "missing" }
        Thread({
            try {
                when (action) {
                    ACTION_CONFIGURE_LOCKDOWN -> {
                        val vpnPackage = intent?.getStringExtra(EXTRA_VPN_PACKAGE)
                        require(!vpnPackage.isNullOrBlank()) { "VPN package missing" }
                        val manager = getSystemService(DevicePolicyManager::class.java)
                        val admin = ComponentName(this, VelumTestDeviceAdminReceiver::class.java)
                        manager.setAlwaysOnVpnPackage(admin, vpnPackage, true)
                        Log.i(TAG, "LOCKDOWN_CONFIGURED[" + nonce + "]=true")
                    }
                    ACTION_CLEAR_LOCKDOWN -> {
                        val manager = getSystemService(DevicePolicyManager::class.java)
                        val admin = ComponentName(this, VelumTestDeviceAdminReceiver::class.java)
                        manager.setAlwaysOnVpnPackage(admin, null, false)
                        Log.i(TAG, "LOCKDOWN_CLEARED[" + nonce + "]=true")
                    }
                    ACTION_PROBE_NETWORK -> {
                        val result = try {
                            Socket().use { socket -> socket.connect(InetSocketAddress("1.1.1.1", 443), 5_000) }
                            "CONNECTED"
                        } catch (error: Exception) {
                            "BLOCKED:" + error.javaClass.simpleName
                        }
                        Log.i(TAG, "LOCKDOWN_PROBE[" + nonce + "]=" + result)
                    }
                    else -> Log.e(TAG, "UNKNOWN_ACTION[" + nonce + "]=" + action)
                }
            } catch (error: Exception) {
                Log.e(TAG, "SERVICE_ERROR[" + nonce + "]=" + error.javaClass.simpleName, error)
            } finally {
                stopSelfResult(startId)
            }
        }, "velum-test-dpc").apply { isDaemon = true }.start()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val TAG = "VelumTestDpc"
        const val ACTION_CONFIGURE_LOCKDOWN = "com.rollinkxx.velum.TEST_CONFIGURE_LOCKDOWN"
        const val ACTION_CLEAR_LOCKDOWN = "com.rollinkxx.velum.TEST_CLEAR_LOCKDOWN"
        const val ACTION_PROBE_NETWORK = "com.rollinkxx.velum.TEST_PROBE_NETWORK"
        const val EXTRA_VPN_PACKAGE = "vpnPackage"
        const val EXTRA_NONCE = "nonce"
    }
}
