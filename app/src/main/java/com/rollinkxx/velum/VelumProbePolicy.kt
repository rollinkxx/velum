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

    fun speedEndpointFor(host: String, registrationHost: String?, wgPort: Int): String? {
        if (host == registrationHost || !VelumFormat.isIpLiteral(host)) return null
        val safeHost = if (VelumFormat.isIpv6(host)) "[$host]" else host
        return "$safeHost:$wgPort"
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
