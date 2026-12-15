package com.rollinkxx.velum

/** Kebijakan murni untuk input dan cache proba endpoint. */
object VelumProbePolicy {
    fun sanitizeDohCandidates(raw: String?): List<String> = raw
        ?.split(',')
        ?.asSequence()
        ?.map(String::trim)
        ?.filter(VelumFormat::isIpLiteral)
        ?.filter(VelumAddress::isGloballyRoutable)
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
        if (doh.isEmpty()) return static
        if (static.isEmpty()) return doh
        val merged = LinkedHashSet<String>()
        merged.addAll(static)
        merged.addAll(doh)
        return merged.take(VelumDoh.MAX_STORED).toList()
    }

    fun speedEndpointFor(host: String, registrationHost: String?): String? {
        if (host == registrationHost || !VelumFormat.isIpLiteral(host)) return null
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
     * Host yang boleh dipakai sebagai endpoint WireGuard: rentang ingress resmi
     * (`162.159.192.0/24`, `162.159.193.0/24`, `2606:4700:100::/48`) atau host
     * registrasi resmi. Endpoint tersimpan di luar daftar ini — sisa pemilihan versi
     * lama — tidak akan pernah menghasilkan handshake.
     */
    fun isWarpIngressHost(host: String): Boolean {
        val bersih = host.trim().lowercase().removeSurrounding("[", "]")
        if (bersih.isEmpty()) return false
        if (bersih == VelumUpstream.ENGAGE_HOST) return true
        if (VelumFormat.isIpv4(bersih)) {
            return bersih.startsWith("162.159.192.") || bersih.startsWith("162.159.193.")
        }
        if (VelumFormat.isIpv6(bersih)) return bersih.startsWith("2606:4700:100:")
        return false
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
