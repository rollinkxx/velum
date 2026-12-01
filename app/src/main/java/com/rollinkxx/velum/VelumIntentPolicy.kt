package com.rollinkxx.velum

/**
 * Keputusan murni untuk pembersihan operasi yang kalah balapan niat.
 *
 * Aturan: operasi basi hanya boleh mematikan tunnel bila niat terbaru memang OFF.
 * Bila niat terbaru adalah sambung, operasi basi harus diam agar tidak mematikan
 * tunnel yang sedang dibangun pemilik baru.
 */
internal object VelumIntentPolicy {
    fun shouldDownAfterFailedConnect(intentStale: Boolean, desiredUp: Boolean): Boolean =
        !intentStale || !desiredUp

    fun shouldUnregister(intentStale: Boolean): Boolean = !intentStale

    fun shouldReportCancelFailure(persisted: Boolean): Boolean = !persisted
}
