package com.rollinkxx.velum

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * Titik masuk proses. Satu-satunya alasan kelas ini ada: callback Always-on VPN milik
 * library WireGuard harus terpasang SEBELUM sistem memulai `GoBackend$VpnService`.
 * `VpnService.onCreate()`/`onStartCommand()` berjalan sebelum Activity atau objek
 * [VelumTunnel] pertama kali disentuh, jadi Application.onCreate adalah satu-satunya
 * tempat yang cukup awal.
 */
class VelumApp : Application() {
    override fun onCreate() {
        super.onCreate()
        VelumAlwaysOn.install(this)
        // Satu jalur pemulihan per proses: tanpa ini, sesi yang mati bersama proses
        // tidak pernah kembali meski pengguna masih menginginkan VPN (AUD-STAB-001).
        VelumAsync.worker.execute { runCatching { VelumResume.resumeIfNeeded(this) } }
        registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private var started = 0

            override fun onActivityStarted(activity: Activity) {
                started++
                isForeground = true
            }

            override fun onActivityStopped(activity: Activity) {
                started = (started - 1).coerceAtLeast(0)
                isForeground = started > 0
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    companion object {
        /**
         * Apakah ada Activity yang sedang terlihat. Dipakai untuk membedakan kegagalan
         * backend saat pengguna memakai aplikasi dari penghentian VPN di Settings saat
         * aplikasi di latar (FA-01).
         */
        @Volatile
        var isForeground: Boolean = false
            internal set
    }
}
