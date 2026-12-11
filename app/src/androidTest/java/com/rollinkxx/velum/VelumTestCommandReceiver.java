package com.rollinkxx.velum;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Network probe in the androidTest APK process, which has its own UID and is not
 * the VPN package. Written in Java because the test APK does not package the
 * Kotlin runtime; when this receiver runs standalone only its own APK is loaded.
 */
public class VelumTestCommandReceiver extends BroadcastReceiver {
    public static final String TAG = "VelumTestDpc";
    private static final String ACTION_PREFIX = "com.rollinkxx.velum.TEST_";
    public static final String ACTION_PROBE_NETWORK = ACTION_PREFIX + "PROBE_NETWORK";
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
                    if (ACTION_PROBE_NETWORK.equals(action)) {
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
