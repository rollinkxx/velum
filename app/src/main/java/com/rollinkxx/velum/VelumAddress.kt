package com.rollinkxx.velum

/**
 * Pemeriksaan rentang alamat IP, murni (tanpa Android framework dan tanpa DNS lookup)
 * supaya teruji unit di JVM.
 */
object VelumAddress {

    /**
     * Alamat interface tunnel (field `addresses.v4`) yang layak dipasang. Berbeda dari
     * [isGloballyRoutable]: WARP memang memberi alamat privat (mis. `172.16.0.2`), jadi
     * rentang privat sah di sini. Yang ditolak hanya alamat yang tidak mungkin menjadi
     * alamat interface: unspecified (`0.0.0.0`), loopback (`127.0.0.0/8`), dan broadcast
     * terbatas (`255.255.255.255`). Respons upstream berbentuk benar tetapi berisi alamat
     * seperti itu akan membuat tunnel gagal dibangun tanpa sebab yang jelas.
     */
    fun isUsableTunnelAddress(host: String): Boolean {
        if (!VelumFormat.isIpv4(host)) return false
        val o = host.split('.').map(String::toInt)
        if (o[0] == 0) return false
        if (o[0] == 127) return false
        if (o[0] == 255 && o[1] == 255 && o[2] == 255 && o[3] == 255) return false
        return true
    }

    /**
     * Apakah [host] literal IP yang bisa dirutekan secara global (bukan loopback, privat,
     * link-local, multicast, tidak ditentukan, atau rentang dokumentasi/benchmark).
     *
     * Dipakai untuk data dari sumber yang tidak dipin (jawaban DoH): kandidat endpoint
     * tunnel tidak pernah sah berada di rentang itu, dan menerimanya hanya membuang
     * waktu proba serta memungkinkan jawaban DNS yang dibajak mengarahkan UDP ke
     * jaringan lokal.
     */
    fun isGloballyRoutable(host: String): Boolean = when {
        VelumFormat.isIpv4(host) -> {
            val o = host.split('.').map(String::toInt)
            val a = o[0]
            val b = o[1]
            val c = o[2]
            when {
                a == 0 || a == 10 || a == 127 -> false
                a >= 224 -> false // multicast, dicadangkan, broadcast
                a == 100 && b in 64..127 -> false // CGNAT
                a == 169 && b == 254 -> false
                a == 172 && b in 16..31 -> false
                a == 192 && b == 168 -> false
                a == 192 && b == 0 && (c == 0 || c == 2) -> false
                a == 198 && b in 18..19 -> false
                a == 198 && b == 51 && c == 100 -> false
                a == 203 && b == 0 && c == 113 -> false
                else -> true
            }
        }
        VelumFormat.isIpv6(host) -> {
            val groups = host.split(':')
            val first = groups[0].toIntOrNull(16)
            val second = groups.getOrNull(1)?.takeIf { it.isNotEmpty() }?.toIntOrNull(16)
            // Hanya unicast global 2000::/3; selain itu (::, ::1, fe80::/10, fc00::/7,
            // ff00::/8, IPv4-mapped) ditolak. 2001:db8::/32 adalah rentang dokumentasi.
            first != null && (first and 0xE000) == 0x2000 && !(first == 0x2001 && second == 0x0db8)
        }
        else -> false
    }
}
