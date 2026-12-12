package com.rollinkxx.velum

import com.wireguard.android.backend.Tunnel

/**
 * State sesi foreground untuk popup pembaruan. Objek ini hidup di level proses
 * (lihat `MainActivity`), sehingga rotasi Activity tidak membuka sesi baru.
 */
class UpdatePopupSession {
    private var active = false
    var shown = false
        private set
    var dismissed = false
        private set

    fun onForegroundStart(isRecreation: Boolean) {
        if (!active) {
            active = true
            shown = false
            dismissed = false
        }
    }

    fun onForegroundStop(isChangingConfigurations: Boolean) {
        if (!isChangingConfigurations) active = false
    }

    fun canShow(): Boolean = active && !shown && !dismissed

    fun markShown() {
        shown = true
    }

    fun markLater() {
        dismissed = true
    }
}

/**
 * Keputusan tampil/tidaknya popup. Tidak menyentuh Android UI supaya aturan
 * "sekali per sesi", "tunggu tunnel DOWN", dan "antre saat dialog lain terbuka"
 * bisa diuji langsung.
 */
class UpdatePopupController(private val session: UpdatePopupSession) {
    var available: UpdateResult.Available? = null
        private set
    private var tunnelDown = false
    private var connectionIdle = true
    private var dialogOpen = false

    fun onForegroundStart(isRecreation: Boolean) = session.onForegroundStart(isRecreation)

    fun onForegroundStop(isChangingConfigurations: Boolean) =
        session.onForegroundStop(isChangingConfigurations)

    fun setAvailable(release: UpdateResult.Available?) {
        available = release
    }

    fun onTunnelState(state: Tunnel.State, connection: ConnectionUiState) {
        tunnelDown = state != Tunnel.State.UP
        connectionIdle = connection == ConnectionUiState.IDLE
    }

    fun setDialogOpen(open: Boolean) {
        dialogOpen = open
    }

    fun canShow(): Boolean =
        available != null && session.canShow() && tunnelDown && connectionIdle && !dialogOpen

    fun markShown() = session.markShown()

    fun markLater() = session.markLater()
}
