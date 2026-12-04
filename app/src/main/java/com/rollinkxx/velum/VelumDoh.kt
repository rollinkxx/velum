package com.rollinkxx.velum

import org.json.JSONObject

/**
 * Parse respons DNS-over-HTTPS (skema `application/dns-json` sebagaimana dilayani
 * `cloudflare-dns.com/dns-query`) — murni supaya teruji unit di JVM.
 *
 * Jawaban DoH yang aneh (rekaman selain A, HTML portal tawanan, JSON rusak) harus
 * menjadi daftar KOSONG, bukan pengecualian: pemanggil jatuh ke daftar statis, dan
 * itulah satu-satunya perilaku aman.
 */
object VelumDoh {

    /**
     * Batas kandidat yang disimpan dari satu respons: pool proba punya anggaran total
     * detik, dan jawaban abnormal tidak boleh meledakkannya atau membanjiri penyimpanan.
     */
    const val MAX_STORED = 16

    /**
     * Alamat IP unik (A `type=1` dan AAAA `type=28`) dari bagian `Answer`, urut mengikuti
     * respons, dibatasi [MAX_STORED]. Masukan cacat menghasilkan daftar kosong.
     */
    fun parseAddresses(json: String): List<String> = parseTypes(json, setOf(1, 28))

    /** Kompatibilitas: hanya rekaman A (IPv4). */
    fun parseARecords(json: String): List<String> = parseTypes(json, setOf(1))

    private fun parseTypes(json: String, types: Set<Int>): List<String> {
        val root = try {
            JSONObject(json)
        } catch (e: Exception) {
            return emptyList()
        }
        val answers = root.optJSONArray("Answer") ?: return emptyList()
        val out = LinkedHashSet<String>()
        for (i in 0 until answers.length()) {
            val a = answers.optJSONObject(i) ?: continue
            if (a.optInt("type") !in types) continue
            val data = a.optString("data", "").trim()
            if ((VelumFormat.isIpv4(data) || VelumFormat.isIpv6(data)) &&
                VelumAddress.isGloballyRoutable(data)
            ) {
                out.add(data)
            }
        }
        return out.take(MAX_STORED)
    }
}
