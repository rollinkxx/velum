package com.rollinkxx.velum

/**
 * Keputusan murni pemicu pantulan dari perubahan validasi jaringan (T2).
 *
 * Perubahan `validated` (true->false atau false->true) memicu pantulan, tetapi network
 * milik tunnel sendiri (VPN) diabaikan agar pantulan tidak memicu dirinya sendiri.
 */
object NetworkTriggerPolicy {
    fun shouldBounce(prevValidated: Boolean, nowValidated: Boolean, fromOwnTunnel: Boolean): Boolean {
        if (fromOwnTunnel) return false
        return prevValidated != nowValidated
    }
}
