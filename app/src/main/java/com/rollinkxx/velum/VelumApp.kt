package com.rollinkxx.velum

import android.app.Application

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
    }
}
