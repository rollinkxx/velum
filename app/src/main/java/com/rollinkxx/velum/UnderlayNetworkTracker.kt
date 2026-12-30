package com.rollinkxx.velum

/**
 * Pelacak jaringan **di bawah** VPN (AUD-STAB-003).
 *
 * Saat tunnel UP, jaringan default adalah VPN itu sendiri, sehingga callback default
 * tidak lagi melaporkan Wi-Fi/seluler. Perubahan di lapisan bawah hanya terlihat lewat
 * `NetworkRequest` dengan `NET_CAPABILITY_NOT_VPN`; kelas ini memutuskan apakah satu
 * kejadian pantas memicu pantulan.
 *
 * Aturannya: kemunculan jaringan baru, hilangnya jaringan yang dikenal, dan perubahan
 * status tervalidasi semuanya layak. Kejadian berulang tanpa perubahan tidak memicu
 * pantulan, sehingga badai callback tidak menjadi badai recovery.
 */
class UnderlayNetworkTracker {
    private var known = false
    private var validated = false

    fun onAvailable(validatedNow: Boolean): Boolean {
        val changed = !known || validated != validatedNow
        known = true
        validated = validatedNow
        return changed
    }

    fun onLost(): Boolean {
        val changed = known
        known = false
        validated = false
        return changed
    }

    fun onCapabilitiesChanged(validatedNow: Boolean): Boolean {
        val changed = known && validated != validatedNow
        validated = validatedNow
        return changed
    }

    fun reset() {
        known = false
        validated = false
    }
}
