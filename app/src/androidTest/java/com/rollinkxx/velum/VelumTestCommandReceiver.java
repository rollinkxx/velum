package com.rollinkxx.velum;

import android.app.admin.DevicePolicyManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Commands for the Device Owner test APK. This receiver is intentionally not
 * protected by BIND_DEVICE_ADMIN: adb shell cannot send that permission, but the
 * receiver still runs under the androidTest APK UID that owns the device.
 *
 * <p>Written in Java because the test APK does not package the Kotlin runtime; when
 * this receiver runs as a standalone process, only its own APK classes are loaded.
 */
public class VelumTestCommandReceiver extends BroadcastReceiver {
    public static final String TAG = "VelumTestDpc";
    private static final String ACTION_PREFIX = "com.rollinkxx.velum.TEST_";
    public static final String ACTION_CONFIGURE_LOCKDOWN = ACTION_PREFIX + "CONFIGURE_LOCKDOWN";
    public static final String ACTION_CLEAR_LOCKDOWN = ACTION_PREFIX + "CLEAR_LOCKDOWN";
    public static final String ACTION_PROBE_NETWORK = ACTION_PREFIX + "PROBE_NETWORK";
    public static final String EXTRA_VPN_PACKAGE = "vpnPackage";
    public static final String EXTRA_NONCE = "nonce";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null || !action.startsWith(ACTION_PREFIX)) {
            return;
        }
        String nonce = intent.getStringExtra(EXTRA_NONCE);
        final String commandNonce = nonce == null || nonce.isEmpty() ? "missing" : nonce;
        final PendingResult pending = goAsync();
        final Context appContext = context.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (ACTION_CONFIGURE_LOCKDOWN.equals(action)) {
                        String vpnPackage = intent.getStringExtra(EXTRA_VPN_PACKAGE);
                        if (vpnPackage == null || vpnPackage.isEmpty()) {
                            throw new IllegalArgumentException("VPN package missing");
                        }
                        DevicePolicyManager manager =
                                appContext.getSystemService(DevicePolicyManager.class);
                        ComponentName admin = new ComponentName(
                                appContext, VelumTestDeviceAdminReceiver.class);
                        manager.setAlwaysOnVpnPackage(admin, vpnPackage, true);
                        Log.i(TAG, "LOCKDOWN_CONFIGURED[" + commandNonce + "]=true");
                    } else if (ACTION_CLEAR_LOCKDOWN.equals(action)) {
                        DevicePolicyManager manager =
                                appContext.getSystemService(DevicePolicyManager.class);
                        ComponentName admin = new ComponentName(
                                appContext, VelumTestDeviceAdminReceiver.class);
                        manager.setAlwaysOnVpnPackage(admin, null, false);
                        Log.i(TAG, "LOCKDOWN_CLEARED[" + commandNonce + "]=true");
                    } else if (ACTION_PROBE_NETWORK.equals(action)) {
                        String result;
                        try {
                            Socket socket = new Socket();
                            try {
                                socket.connect(new InetSocketAddress("1.1.1.1", 443), 5_000);
                                result = "CONNECTED";
                            } finally {
                                socket.close();
                            }
                        } catch (Exception error) {
                            result = "BLOCKED:" + error.getClass().getSimpleName();
                        }
                        Log.i(TAG, "LOCKDOWN_PROBE[" + commandNonce + "]=" + result);
                    }
                } catch (Exception error) {
                    Log.e(TAG, "COMMAND_ERROR[" + commandNonce + "]="
                            + error.getClass().getSimpleName(), error);
                } finally {
                    pending.finish();
                }
            }
        }, "velum-test-dpc").start();
    }
}
