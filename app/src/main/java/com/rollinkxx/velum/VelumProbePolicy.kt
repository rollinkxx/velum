package com.rollinkxx.velum

/** Kebijakan murni untuk input dan cache proba endpoint. */
object VelumProbePolicy {
    fun sanitizeDohCandidates(raw: String?): List<String> = raw
        ?.split(',')
        ?.asSequence()
        ?.map(String::trim)
        ?.filter(VelumFormat::isIpLiteral)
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

    fun speedEndpointFor(host: String, registrationHost: String?, wgPort: Int): String? {
        if (host == registrationHost || !VelumFormat.isIpLiteral(host)) return null
        val safeHost = if (VelumFormat.isIpv6(host)) "[$host]" else host
        return "$safeHost:$wgPort"
    }

    fun shouldInvalidateSpeed(current: String?, failed: String?): Boolean =
        !failed.isNullOrEmpty() && current == failed

    /**
     * Host yang gagal harus tetap dikecualikan walau invalidasi cache membuat
     * effectiveEndpoint berpindah kembali ke endpoint registrasi sebelum fallback
     * mengukur kandidat. Prioritaskan endpoint yang benar-benar dicoba.
     */
    fun failingHostToExclude(attemptedEndpoint: String?, currentEndpoint: String?): String? =
        attemptedEndpoint?.let(VelumFormat::hostPart)?.takeIf { it.isNotBlank() }
            ?: currentEndpoint?.let(VelumFormat::hostPart)?.takeIf { it.isNotBlank() }

    /** Urutan prioritas endpoint efektif; satu sumber untuk Prefs dan pengujian. */
    fun effectiveEndpoint(
        manual: String?,
        pending: String?,
        working: String?,
        speed: String?,
        registration: String?
    ): String? = manual ?: pending ?: working ?: speed ?: registration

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
