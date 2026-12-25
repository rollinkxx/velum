package com.rollinkxx.velum

/**
 * Keputusan murni untuk pemicu recovery otomatis.
 *
 * Memisahkan guard niat dari Android callback agar aturan yang mencegah tunnel hidup
 * kembali setelah Putuskan dapat diuji tanpa perangkat.
 */
object VelumRecoveryDecision {
    enum class Trigger {
        BOOT_OR_UPDATE,
        TUNNEL_DOWN,
        NETWORK
    }

    /** Tindakan untuk satu transisi DOWN yang dilaporkan backend WireGuard. */
    enum class DownAction {
        /** DOWN diminta aplikasi (mis. restart endpoint): jangan sentuh intent/monitor. */
        NONE,

        /** VpnService dihentikan sistem/Settings saat sebelumnya UP: batalkan niat dan monitor. */
        CANCEL_INTENT,

        /** DOWN tak terduga saat sebelumnya bukan UP: coba pulihkan bila wasUp masih true. */
        RECOVER
    }

    /**
     * Klasifikasi DOWN. DOWN yang diminta aplikasi (`restart`) **tidak** boleh memicu
     * recovery: rotasi endpoint sudah memiliki state machine sendiri, dan memulihkan lagi
     * di jalur ini membuat dua operasi `up()/restart()` berjalan bersamaan.
     *
     * DOWN tak diminta saat sebelumnya UP dan aplikasi terlihat dianggap kegagalan
     * backend yang layak dipulihkan (FA-01). Bila aplikasi di latar, DOWN itu lebih
     * mungkin penghentian dari Settings/sistem, jadi niat dibatalkan seperti sebelumnya.
     */
    fun downAction(
        expectedDown: Boolean,
        previousUp: Boolean,
        appForeground: Boolean
    ): DownAction = when {
        expectedDown -> DownAction.NONE
        previousUp && !appForeground -> DownAction.CANCEL_INTENT
        else -> DownAction.RECOVER
    }

    fun shouldSchedule(
        trigger: Trigger,
        wasUp: Boolean,
        registered: Boolean,
        tunnelUp: Boolean,
        bouncing: Boolean,
        intentStale: Boolean
    ): Boolean {
        if (!wasUp || !registered || bouncing || intentStale) return false
        if (trigger == Trigger.TUNNEL_DOWN || trigger == Trigger.BOOT_OR_UPDATE) {
            return !tunnelUp
        }
        return true
    }
}
