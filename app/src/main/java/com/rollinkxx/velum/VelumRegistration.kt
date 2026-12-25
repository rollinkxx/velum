package com.rollinkxx.velum

import org.json.JSONObject
import java.io.IOException

/**
 * Parse & validasi respons registrasi perangkat (`POST /reg`).
 *
 * Murni (tanpa Android framework) supaya teruji unit. Alasannya: bila bentuk
 * respons upstream berubah atau sebuah field penting kosong, kegagalannya harus
 * muncul di sini dengan pesan yang jelas — bukan sebagai registrasi "sukses"
 * berdata kosong yang baru terasa saat tunnel gagal dibentuk dan pengguna tidak
 * tahu penyebabnya.
 */
object VelumRegistration {

    private const val WG_PORT = VelumUpstream.WG_PORT

    /** Hasil registrasi yang sudah divalidasi. */
    data class Result(
        val id: String,
        val token: String,
        val addressV4: String,
        /** Alamat IPv6 bila ada; null bila tidak dikirim upstream. */
        val addressV6: String?,
        val peerPublicKey: String,
        /** Endpoint siap pakai (selalu berbentuk `host:port`). */
        val endpoint: String
    )

    /**
     * Body `POST /reg`, mengikuti `RegistrationRequest` klien resmi (hasil dekompilasi):
     * `key`, `install_id`, `fcm_token`, `tos`, `model`, `serial_number`, `os_version`,
     * `locale`. `type` dan `warp_enabled` dipertahankan (gaya wgcf) karena tidak
     * merugikan dan menjaga akun tetap bertanda WARP. `os_version` dan `model` dihilangkan
     * bila tidak diketahui, bukan dikirim kosong.
     */
    fun buildRequestBody(
        publicKey: String,
        tos: String,
        serial: String,
        osVersion: String?,
        model: String?,
        locale: String = "id_ID"
    ): JSONObject {
        val body = JSONObject()
            .put("key", publicKey)
            .put("install_id", "")
            .put("fcm_token", "")
            .put("tos", tos)
            .put("model", model?.takeIf { it.isNotBlank() } ?: "Android")
            .put("type", "Android")
            .put("locale", locale)
            .put("serial_number", serial)
            .put("warp_enabled", true)
        osVersion?.takeIf { it.isNotBlank() }?.let { body.put("os_version", it) }
        return body
    }

    /** Respons registrasi tidak bisa dipakai: field wajib hilang atau kosong. */
    class BadResponse(message: String) : IOException(message)

    @Throws(BadResponse::class)
    fun parse(json: String): Result {
        val root = try {
            JSONObject(json)
        } catch (e: Exception) {
            throw BadResponse("respons bukan JSON: ${e.message}")
        }
        val config = root.optJSONObject("config") ?: throw BadResponse("respons tanpa objek config")
        val iface = config.optJSONObject("interface") ?: throw BadResponse("config tanpa objek interface")
        val addresses = iface.optJSONObject("addresses") ?: throw BadResponse("interface tanpa objek addresses")
        val peers = config.optJSONArray("peers") ?: throw BadResponse("config tanpa array peers")
        val peer = peers.optJSONObject(0) ?: throw BadResponse("config tanpa peer pertama")
        val v4 = addresses.wajib("v4")
        // isUsableTunnelAddress sudah mencakup pemeriksaan sintaks IPv4.
        if (!VelumAddress.isUsableTunnelAddress(v4)) throw BadResponse("address v4 tidak sah")
        val v6 = addresses.optString("v6", "").trim().takeIf { it.isNotBlank() }
        if (v6 != null && !VelumFormat.isIpv6(v6)) throw BadResponse("address v6 tidak sah")
        val peerKey = peer.wajib("public_key")
        if (!isWireGuardKey(peerKey)) throw BadResponse("public_key tidak sah")
        return Result(
            id = root.wajib("id"),
            token = root.wajib("token"),
            addressV4 = v4,
            addressV6 = v6,
            peerPublicKey = peerKey,
            endpoint = pickEndpoint(
                v4Raw = peer.optJSONObject("endpoint")?.optString("v4", ""),
                host = peer.optJSONObject("endpoint")?.optString("host", "")
            )
        )
    }

    /**
     * Kunci WireGuard 32 byte dalam Base64 selalu 44 karakter: 43 karakter body + satu '='.
     *
     * Alfabet diperiksa eksplisit sebagai ASCII karena `Char.isLetterOrDigit()` juga
     * menerima huruf/digit Unicode (mis. huruf beraksen), yang bukan Base64 sah dan tidak
     * akan bisa di-decode oleh backend WireGuard.
     */
    private fun isWireGuardKey(value: String): Boolean {
        if (value.length != 44 || value[43] != '=') return false
        return value.asSequence().take(43).all { it in BASE64_BODY }
    }

    private const val BASE64_BODY =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    /**
     * Memilih endpoint registrasi seperti klien resmi: bila respons membawa `endpoint.v4`
     * (bentuk `IP:0`), pakai IP itu dengan port WireGuard — tanpa DNS. Klien resmi
     * (hasil dekompilasi) memang mengambil IP dari `peers[0].endpoint.v4` dan bahkan
     * menimpa resolusi DNS untuk `engage.cloudflareclient.com`, sedangkan nama domain itu
     * bisa diblokir/diracuni DNS jaringan. IP yang tidak sah atau tidak routable diabaikan
     * dan jatuh ke `endpoint.host` (perilaku lama).
     */
    fun pickEndpoint(v4Raw: String?, host: String?): String {
        val ip = v4Raw?.trim()?.takeIf { it.isNotEmpty() }
            ?.let(VelumFormat::hostPart)
            ?.takeIf { VelumFormat.isIpv4(it) && VelumAddress.isGloballyRoutable(it) }
        return if (ip != null) "$ip:$WG_PORT" else normalizeEndpoint(host)
    }

    /**
     * Bentuk akhir endpoint: host kosong → endpoint cadangan; host tanpa port →
     * dilengkapi port WireGuard, karena `Peer.Builder.parseEndpoint` menolak host
     * yang tidak berport.
     */
    fun normalizeEndpoint(host: String?): String {
        val trimmed = host?.trim().orEmpty()
        if (trimmed.isEmpty()) return VelumUpstream.DEFAULT_ENDPOINT
        return VelumFormat.normalizeEndpoint(trimmed, WG_PORT)
            ?: throw BadResponse("endpoint registrasi tidak sah")
    }

    private fun JSONObject.wajib(key: String): String {
        val nilai = optString(key, "").trim()
        if (nilai.isEmpty()) throw BadResponse("field wajib '$key' hilang atau kosong")
        return nilai
    }
}
