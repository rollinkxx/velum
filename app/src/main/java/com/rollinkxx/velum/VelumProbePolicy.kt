package com.rollinkxx.velum

/** Kebijakan murni untuk input dan cache proba endpoint. */
object VelumProbePolicy {
    fun sanitizeDohCandidates(raw: String?): List<String> = raw
        ?.split(',')
        ?.asSequence()
        ?.map(String::trim)
        ?.filter(VelumFormat::isIpLiteral)
        ?.filter(VelumAddress::isGloballyRoutable)
        ?.filter(::isWarpIngressHost)
        ?.distinct()
        ?.take(VelumDoh.MAX_STORED)
        ?.toList()
        .orEmpty()

    /**
     * Gabungkan kandidat DoH dengan daftar statis. DoH tidak boleh menggantikan
     * seluruh daftar: bila respons hanya berisi AAAA (atau sebagian kecil alamat),
     * jaringan IPv4 akan kehilangan kandidat fallback yang selama ini terbukti ada.
     * Daftar statis dipertahankan utuh; DoH hanya mengisi sisa kuota.
     */
    fun candidatesFor(dohRaw: String?, static: List<String>): List<String> {
        val doh = sanitizeDohCandidates(dohRaw)
        val safeStatic = static.filter(::isWarpIngressHost)
        if (doh.isEmpty()) return safeStatic
        if (safeStatic.isEmpty()) return doh
        val merged = LinkedHashSet<String>()
        merged.addAll(safeStatic)
        merged.addAll(doh)
        return merged.take(VelumDoh.MAX_STORED).toList()
    }

    fun speedEndpointFor(host: String, registrationHost: String?): String? {
        if (host == registrationHost || !VelumFormat.isIpLiteral(host) || !isWarpIngressHost(host)) return null
        val safeHost = if (VelumFormat.isIpv6(host)) "[$host]" else host
        return safeHost + ":" + VelumUpstream.WG_PORT
    }

    /**
     * IPv4 lebih dulu, IPv6 terakhir (urutan relatif dipertahankan). TCP:443 yang
     * terjawab lewat IPv6 bukan bukti UDP WireGuard ke alamat itu bisa lewat, sedangkan
     * IPv4 anycast adalah jalur yang terbukti; jaringan seluler yang IPv6-nya hanya
     * meneruskan TCP akan menghabiskan seluruh anggaran fallback pada IPv6 bila ia di depan.
     */
    fun preferIpv4(ranked: List<String>): List<String> =
        ranked.filterNot(VelumFormat::isIpv6) + ranked.filter(VelumFormat::isIpv6)

    /**
     * Pemenang proba untuk endpoint utama: tercepat yang BUKAN IPv6. IPv6 hanya boleh
     * muncul di tahap fallback, atau sebagai endpoint yang sudah terbukti handshake.
     */
    fun primaryChoice(ranked: List<String>): String? =
        ranked.firstOrNull { !VelumFormat.isIpv6(it) }


    /**
     * Host endpoint untuk registrasi consumer WARP. Jangan campur rentang Cloudflare
     * One/Zero Trust (162.159.193.0/24 dan 2606:4700:100::/48): kunci registrasi
     * consumer tidak otomatis sah pada ingress organisasi.
     */
    fun isWarpIngressHost(host: String): Boolean {
        val bersih = host.trim().lowercase().removeSurrounding("[", "]")
        if (bersih.isEmpty()) return false
        if (bersih == VelumUpstream.ENGAGE_HOST) return true
        if (VelumFormat.isIpv4(bersih)) return bersih.startsWith("162.159.192.")
        if (VelumFormat.isIpv6(bersih)) return isConsumerWarpIpv6(bersih)
        return false
    }

    /**
     * IPv6 consumer WARP memetakan IPv4 162.159.192.x pada 32 bit terakhir
     * di bawah prefix 2606:4700:d0::/64. Ekspansi dilakukan sendiri agar helper
     * murni ini tidak pernah memicu DNS lookup.
     */
    private fun isConsumerWarpIpv6(host: String): Boolean {
        if (!VelumFormat.isIpv6(host)) return false
        val halves = host.split("::", limit = 2)
        val left = halves[0].takeIf { it.isNotEmpty() }?.split(':').orEmpty()
        val right = if (halves.size == 2) {
            halves[1].takeIf { it.isNotEmpty() }?.split(':').orEmpty()
        } else {
            emptyList()
        }
        val missing = 8 - left.size - right.size
        if (missing < 0 || (halves.size == 1 && missing != 0) || (halves.size == 2 && missing < 1)) {
            return false
        }
        val groups = left + List(missing) { "0" } + right
        if (groups.size != 8) return false
        val words = groups.map { it.toIntOrNull(16) ?: return false }
        return words[0] == 0x2606 &&
            words[1] == 0x4700 &&
            words[2] == 0x00d0 &&
            words[3] == 0 && words[4] == 0 && words[5] == 0 &&
            words[6] == 0xa29f &&
            words[7] in 0xc000..0xc0ff
    }

    /**
     * Endpoint cache hanya dipertahankan untuk host ingress WARP yang sah.
     * Port default/fallback resmi dipertahankan; port nonstandar dinormalisasi ke 2408.
     */
    fun allowedStoredEndpoint(endpoint: String?): String? {
        val nilai = endpoint?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (!isWarpIngressHost(VelumFormat.hostPart(nilai))) return null
        return forceWireGuardPort(nilai)
    }

    /**
     * Pertahankan host dan port WireGuard resmi. Port asing dari cache lama tetap
     * dinormalisasi ke port default 2408.
     */
    fun forceWireGuardPort(endpoint: String?): String? {
        val nilai = endpoint?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val host = VelumFormat.hostPart(nilai).takeIf { it.isNotBlank() } ?: return null
        val requestedPort = when {
            nilai.startsWith("[") -> nilai.substringAfter("]:", "").toIntOrNull()
            nilai.count { it == ':' } == 1 -> nilai.substringAfterLast(':').toIntOrNull()
            else -> null
        }
        val safePort = requestedPort?.takeIf {
            it == VelumUpstream.WG_PORT || it in VelumUpstream.WG_FALLBACK_PORTS
        } ?: VelumUpstream.WG_PORT
        val safeHost = if (VelumFormat.isIpv6(host)) "[$host]" else host
        return "$safeHost:$safePort"
    }

    fun shouldInvalidateSpeed(current: String?, failed: String?): Boolean =
        !failed.isNullOrEmpty() && current == failed

    /** Urutan prioritas endpoint efektif; satu sumber untuk Prefs dan pengujian. */
    fun effectiveEndpoint(
        manual: String?,
        pending: String?,
        working: String?,
        speed: String?,
        registration: String?
    ): String? {
        val selected = manual?.takeIf { it.isNotBlank() }
            ?: avoidEngageDns(pending ?: working ?: speed ?: registration)
        return forceWireGuardPort(selected)
    }

    /**
     * Registrasi lama menyimpan `engage.cloudflareclient.com:2408` (domain). Klien resmi
     * tidak me-resolve nama itu lewat DNS; di sini domain tsb diganti IPv4 anycast statis
     * pertama supaya tunnel tidak bergantung pada DNS jaringan. Endpoint lain (termasuk
     * pilihan manual, yang tidak melewati fungsi ini) dibiarkan.
     */
    fun avoidEngageDns(endpoint: String?): String? {
        if (endpoint == null) return null
        if (!VelumFormat.hostPart(endpoint).equals(VelumUpstream.ENGAGE_HOST, ignoreCase = true)) {
            return forceWireGuardPort(endpoint)
        }
        val ip = VelumUpstream.CANDIDATES.firstOrNull(VelumFormat::isIpv4) ?: return forceWireGuardPort(endpoint)
        return ip + ":" + VelumUpstream.WG_PORT
    }

    /**
     * `workingEndpoint` adalah bukti handshake untuk endpoint OTOMATIS. Saat pengguna
     * memilih endpoint manual, jangan simpan nilai manual itu sebagai bukti otomatis:
     * setelah manual dihapus, nilai tersebut akan tetap menang atas hasil proba.
     */
    fun workingEndpointAfterHandshake(
        effective: String?,
        manualEndpoint: String?,
        existingWorking: String?
    ): String? = if (manualEndpoint != null) existingWorking else effective

    /**
     * Setiap perubahan manual membatalkan bukti handshake yang berasal dari manual lama.
     * Bukti otomatis yang berbeda tetap dipertahankan.
     */
    fun workingEndpointAfterManualChange(
        oldManual: String?,
        workingEndpoint: String?
    ): String? = if (oldManual != null && workingEndpoint == oldManual) null else workingEndpoint
}
