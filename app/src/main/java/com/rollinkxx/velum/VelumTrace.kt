package com.rollinkxx.velum

/**
 * Parsing dan validasi keluaran `cdn-cgi/trace`.
 *
 * Dipisah dari [VelumFormat] karena aturannya berbeda: `parseTrace` hanya membaca,
 * sedangkan [isUsable] menolak halaman HTML yang kebetulan dijawab HTTP 200
 * (portal tawanan). Pemisahan ini membuat tiap aturan punya satu tempat tinggal.
 */
object VelumTrace {

    /** Hasil parse `cdn-cgi/trace`. Nilai yang tidak ada = string kosong. */
    class TraceInfo(val warp: String, val colo: String, val ip: String)

    /** Mem-parse teks `cdn-cgi/trace` baris demi baris (`kunci=nilai`). */
    fun parseTrace(text: String): TraceInfo {
        var warp = ""
        var colo = ""
        var ip = ""
        for (line in text.lineSequence()) {
            when {
                line.startsWith("warp=") -> warp = line.removePrefix("warp=").trim()
                line.startsWith("colo=") -> colo = line.removePrefix("colo=").trim()
                line.startsWith("ip=") -> ip = line.removePrefix("ip=").trim()
            }
        }
        return TraceInfo(warp, colo, ip)
    }

    /**
     * Apakah trace membuktikan lalu lintas lewat jalur ingress WARP.
     * Hanya `on` dan `plus` yang dianggap aktif; `off` dan nilai kosong tidak.
     */
    fun isWarpActive(trace: TraceInfo): Boolean = trace.warp == "on" || trace.warp == "plus"

    /**
     * Apakah hasil parse ini benar-benar berasal dari keluaran `cdn-cgi/trace`.
     *
     * Portal tawanan (captive portal) dan halaman galat proxy menjawab HTTP 200 berisi
     * HTML, yang diparse menjadi tiga bidang kosong. Tanpa pemeriksaan ini keadaan itu
     * dilaporkan sebagai "Belum aktif" — seolah tunnelnya tidak bekerja, padahal yang
     * sebenarnya terjadi jaringan ini meminta login lebih dulu.
     */
    fun isUsable(trace: TraceInfo): Boolean {
        val validWarp = trace.warp in setOf("on", "plus", "off")
        val validColo = trace.colo.matches(Regex("[A-Z0-9]{3}"))
        val validIp = VelumFormat.isIpv4(trace.ip) || VelumFormat.isIpv6(trace.ip)
        return validWarp || validColo || validIp
    }
}
