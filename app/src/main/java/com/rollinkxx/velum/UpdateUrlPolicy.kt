package com.rollinkxx.velum

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Satu-satunya kebijakan URL untuk jalur pembaruan.
 *
 * Hanya HTTPS ke host GitHub yang dikenal. Redirect ditangani manual agar setiap
 * tujuan dapat divalidasi sebelum body dibaca; `HttpURLConnection` tidak boleh
 * mengikuti redirect sendiri.
 */
internal object UpdateUrlPolicy {
    const val MAX_REDIRECTS = 5

    private val ALLOWED_HOSTS = setOf(
        "github.com",
        "api.github.com",
        "objects.githubusercontent.com"
    )

    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    /** URL HTTPS yang host, port, dan user-info-nya lolos allowlist. */
    fun parseAllowed(raw: String?): URL? {
        if (raw.isNullOrBlank()) return null
        return runCatching { URL(raw) }.getOrNull()?.takeIf(::isAllowed)
    }

    fun isAllowed(url: URL): Boolean =
        url.protocol.equals("https", ignoreCase = true) &&
            url.userInfo == null &&
            (url.port == -1 || url.port == 443) &&
            url.host?.lowercase(Locale.US)?.let { it in ALLOWED_HOSTS } == true

    /**
     * Resolusi `Location` terhadap URL saat ini.
     *
     * @param redirectsSoFar jumlah redirect yang sudah diikuti. Redirect ke-6
     *   (setelah lima lompatan) ditolak.
     */
    fun resolveRedirect(current: URL, location: String?, redirectsSoFar: Int): URL? {
        if (location.isNullOrBlank() || redirectsSoFar >= MAX_REDIRECTS) return null
        return runCatching { URL(current, location) }.getOrNull()?.takeIf(::isAllowed)
    }

    fun isRedirect(code: Int): Boolean = code in REDIRECT_CODES

    /**
     * Membuka koneksi GET dengan redirect manual. Caller bertanggung jawab menutup
     * koneksi yang dikembalikan.
     */
    @Throws(IOException::class)
    fun openConnection(
        start: URL,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        headers: Map<String, String> = emptyMap()
    ): HttpURLConnection {
        var current = start
        var redirects = 0
        while (true) {
            if (!isAllowed(current)) throw IOException("host pembaruan tidak diizinkan")
            val connection = current.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.requestMethod = "GET"
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.useCaches = false
            for ((name, value) in headers) connection.setRequestProperty(name, value)

            val code = try {
                connection.responseCode
            } catch (e: IOException) {
                connection.disconnect()
                throw e
            }
            if (!isRedirect(code)) return connection

            val location = connection.getHeaderField("Location")
            connection.disconnect()
            current = resolveRedirect(current, location, redirects)
                ?: throw IOException("redirect pembaruan ditolak")
            redirects++
        }
    }
}
